package com.lefilmla.back.daily;

import com.lefilmla.back.events.daily.DailyGameEventPublisher;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.ForbiddenException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Écritures des parties connectées, chacune dans sa transaction et sous verrou de la ligne : deux essais envoyés en
 * même temps (deux onglets) sont appliqués l'un après l'autre, et le second voit le premier.
 */
@Component
public class DailyGameStore {

	private static final TypeReference<List<GuessResult>> GUESS_LIST = new TypeReference<>() {
	};

	private static final TypeReference<List<JokerUse>> JOKER_LIST = new TypeReference<>() {
	};

	private final DailyGameRepository repository;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	private final DailyGameEventPublisher events;

	public DailyGameStore(DailyGameRepository repository, JsonMapper jsonMapper, Clock clock,
			DailyGameEventPublisher events) {
		this.repository = repository;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		this.events = events;
	}

	@Transactional(readOnly = true)
	public Optional<DailyGame> find(UUID userId, LocalDate date) {
		return repository.findByUserIdAndGameDate(userId, date);
	}

	/** Essais enregistrés, du plus ancien au plus récent. */
	public List<GuessResult> guesses(DailyGame game) {
		return jsonMapper.readValue(game.getGuesses(), GUESS_LIST);
	}

	/** Jokers pris, dans l'ordre. */
	public List<JokerUse> jokers(DailyGame game) {
		return jsonMapper.readValue(game.getJokers(), JOKER_LIST);
	}

	/**
	 * Prend un joker au prix du moment. {@code check} vérifie qu'il peut l'être (palier, déjà pris, donnée du film),
	 * sous verrou, d'après les essais et jokers enregistrés ; 403 {@code HINT_LOCKED} sans partie commencée.
	 */
	@Transactional
	public DailyGame useJoker(UUID userId, LocalDate date, Joker joker, JokerCheck check) {
		DailyGame game = repository.findForUpdate(userId, date)
			.orElseThrow(() -> new ForbiddenException("HINT_LOCKED", "Indice pas encore débloqué"));
		if (game.isFinished()) {
			throw gameFinished();
		}
		List<JokerUse> uses = new ArrayList<>(jokers(game));
		check.check(game.getAttempts(), JokerUse.jokers(uses));
		uses.add(JokerUse.paid(joker));
		game.recordJokers(jsonMapper.writeValueAsString(uses));
		return game;
	}

	@FunctionalInterface
	public interface JokerCheck {

		void check(int attempts, List<Joker> used);
	}

	/** Ajoute un essai déjà comparé ; 409 si la partie est finie ou si le film a déjà été proposé. */
	@Transactional
	public DailyGame addGuess(UUID userId, LocalDate date, boolean archive, GuessResult guess) {
		DailyGame game = lockOrCreate(userId, date, archive);
		if (game.isFinished()) {
			throw gameFinished();
		}
		List<GuessResult> guesses = new ArrayList<>(guesses(game));
		if (guesses.stream().anyMatch(previous -> previous.movie().tmdbId() == guess.movie().tmdbId())) {
			throw new ConflictException("ALREADY_GUESSED", "Ce film a déjà été proposé");
		}
		guesses.add(guess);
		int attempts = guesses.size();
		game.recordGuess(jsonMapper.writeValueAsString(guesses), attempts,
				guess.found() ? ScoreCalculator.score(true, attempts, JokerUse.penalty(jokers(game))) : null,
				clock.instant());
		if (guess.found()) {
			published(game);
		}
		return game;
	}

	@Transactional
	public DailyGame giveUp(UUID userId, LocalDate date, boolean archive) {
		DailyGame game = lockOrCreate(userId, date, archive);
		if (game.isFinished()) {
			throw gameFinished();
		}
		game.finish(GameStatus.GAVE_UP, ScoreCalculator.score(false, game.getAttempts()), clock.instant());
		published(game);
		return game;
	}

	/**
	 * Enregistre une partie anonyme recalculée ; 409 {@code GAME_EXISTS} si le compte a déjà une partie ce jour-là.
	 * Ne publie rien : une partie anonyme déjà terminée a été comptée à sa fin, une partie en cours le sera à la
	 * sienne.
	 */
	@Transactional
	public DailyGame importGame(UUID userId, LocalDate date, List<GuessResult> guesses, List<JokerUse> jokers,
			boolean gaveUp) {
		int created = repository.insertIfAbsent(userId, date, jsonMapper.writeValueAsString(guesses), guesses.size(),
				GameStatus.IN_PROGRESS.name(), false, clock.instant());
		if (created == 0) {
			throw new ConflictException("GAME_EXISTS", "Une partie de ce jour est déjà enregistrée sur ton compte");
		}
		DailyGame game = repository.findForUpdate(userId, date).orElseThrow();
		game.recordJokers(jsonMapper.writeValueAsString(jokers));
		boolean found = !guesses.isEmpty() && guesses.getLast().found();
		if (found) {
			game.finish(GameStatus.WON, ScoreCalculator.score(true, guesses.size(), JokerUse.penalty(jokers)),
					clock.instant());
		}
		else if (gaveUp) {
			game.finish(GameStatus.GAVE_UP, 0, clock.instant());
		}
		return game;
	}

	/** Fin de partie comptée dans les statistiques globales, sauf en archive ; dans la transaction de la partie. */
	private void published(DailyGame game) {
		if (!game.isArchive()) {
			events.finished(game.getGameDate(), game.getStatus() == GameStatus.WON, game.getAttempts(),
					game.getScore(), true);
		}
	}

	private DailyGame lockOrCreate(UUID userId, LocalDate date, boolean archive) {
		repository.insertIfAbsent(userId, date, "[]", 0, GameStatus.IN_PROGRESS.name(), archive, clock.instant());
		return repository.findForUpdate(userId, date).orElseThrow();
	}

	private static ConflictException gameFinished() {
		return new ConflictException("GAME_FINISHED", "La partie est déjà terminée");
	}
}
