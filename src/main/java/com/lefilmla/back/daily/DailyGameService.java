package com.lefilmla.back.daily;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.events.daily.DailyGameEventPublisher;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.ForbiddenException;
import com.lefilmla.back.exception.InvalidRequestException;
import com.lefilmla.back.security.AuthenticatedUser;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Partie du film du jour. Toute comparaison se fait ici : le front ne reçoit l'identifiant, le titre et l'affiche du
 * film mystère qu'une fois la partie gagnée ou abandonnée.
 *
 * <p>Joueur anonyme : l'état de sa partie vient de son navigateur (essais déjà faits), la triche est possible et
 * acceptée. Joueur connecté : la partie est en base et fait foi, le nombre d'essais envoyé par le client est ignoré.
 */
@Service
public class DailyGameService {

	static final int MAX_QUERY_LENGTH = 100;

	static final int SEARCH_LIMIT = 10;

	private final DailyMovieService dailyMovies;

	private final TmdbClient tmdbClient;

	private final MovieComparator comparator;

	private final DailyCalendar calendar;

	private final JokerHints jokerHints;

	private final DailyGameStore store;

	private final DailyGameEventPublisher events;

	private final DailyGlobalStatsService globalStats;

	public DailyGameService(DailyMovieService dailyMovies, TmdbClient tmdbClient, MovieComparator comparator,
			DailyCalendar calendar, JokerHints jokerHints, DailyGameStore store,
			DailyGameEventPublisher events, DailyGlobalStatsService globalStats) {
		this.dailyMovies = dailyMovies;
		this.tmdbClient = tmdbClient;
		this.comparator = comparator;
		this.calendar = calendar;
		this.jokerHints = jokerHints;
		this.store = store;
		this.events = events;
		this.globalStats = globalStats;
	}

	/**
	 * {@code attempts} et {@code jokers} : essais faits et jokers pris selon le client, utilisés seulement pour un
	 * anonyme ({@code user} null).
	 */
	public DailyGameInfo info(LocalDate date, AuthenticatedUser user, int attempts, List<Joker> jokers) {
		if (user == null) {
			return new DailyGameInfo(calendar.gameNumber(date), date,
					jokerHints.hints(date, attempts, anonymousUses(jokers)), null);
		}
		DailyGame saved = store.find(user.id(), date).orElse(null);
		Hints hints = saved == null ? jokerHints.hints(date, 0, List.of())
				: jokerHints.hints(date, saved.getAttempts(), store.jokers(saved));
		return new DailyGameInfo(calendar.gameNumber(date), date, hints, saved == null ? null : state(saved));
	}

	/** Films TMDB (pas de séries), les plus populaires d'abord, avec année et affiche pour départager les homonymes. */
	public List<DailyMovieRef> search(String query) {
		String trimmed = query == null ? "" : query.trim();
		if (trimmed.length() > MAX_QUERY_LENGTH) {
			throw new InvalidRequestException("Recherche trop longue (" + MAX_QUERY_LENGTH + " caractères max.)");
		}
		if (trimmed.isEmpty()) {
			return List.of();
		}
		return StreamSupport.stream(tmdbClient.searchMovies(trimmed).path("results").spliterator(), false)
			.filter(movie -> movie.path("id").asLong(0) > 0)
			.sorted(Comparator.comparingDouble((JsonNode movie) -> movie.path("popularity").asDouble(0)).reversed())
			.limit(SEARCH_LIMIT)
			.map(movie -> DailyMovieRef.of(MovieFacts.from(movie, 0)))
			.toList();
	}

	public GuessResponse guess(LocalDate date, AuthenticatedUser user, GuessRequest request) {
		return user == null ? anonymousGuess(date, request) : playerGuess(date, user, request.tmdbId());
	}

	private GuessResponse anonymousGuess(LocalDate date, GuessRequest request) {
		long tmdbId = request.tmdbId();
		Set<Long> previous = new HashSet<>(request.previousGuesses() == null ? List.of() : request.previousGuesses());
		if (previous.contains(tmdbId)) {
			throw new ConflictException("ALREADY_GUESSED", "Ce film a déjà été proposé");
		}
		MovieFacts mystery = mystery(date);
		if (previous.contains(mystery.id())) {
			throw new ConflictException("GAME_FINISHED", "La partie est déjà terminée");
		}
		GuessResult result = compare(tmdbId, mystery);
		int attempts = previous.size() + 1;
		List<JokerUse> uses = anonymousUses(request.jokers());
		Integer score = result.found() ? ScoreCalculator.score(true, attempts, JokerUse.penalty(uses)) : null;
		if (result.found()) {
			events.finished(date, true, attempts, score, false);
		}
		return response(date, result, attempts, result.found() ? GameStatus.WON : GameStatus.IN_PROGRESS, score,
				mystery, uses);
	}

	/** La comparaison (appels TMDB) se fait hors transaction ; l'écriture revérifie doublons et fin de partie sous verrou. */
	private GuessResponse playerGuess(LocalDate date, AuthenticatedUser user, long tmdbId) {
		store.find(user.id(), date).ifPresent(game -> {
			if (game.isFinished()) {
				throw new ConflictException("GAME_FINISHED", "La partie est déjà terminée");
			}
		});
		MovieFacts mystery = mystery(date);
		GuessResult result = compare(tmdbId, mystery);
		DailyGame game = store.addGuess(user.id(), date, isArchive(date), result);
		return response(date, result, game.getAttempts(), game.getStatus(), game.getScore(), mystery,
				store.jokers(game));
	}

	private GuessResponse response(LocalDate date, GuessResult result, int attempts, GameStatus status, Integer score,
			MovieFacts mystery, List<JokerUse> uses) {
		boolean won = status == GameStatus.WON;
		return new GuessResponse(result, attempts, jokerHints.hints(date, attempts, uses), status, won ? score : null,
				won ? DailyMovieRef.of(mystery) : null);
	}

	/**
	 * Prend un joker ; renvoie les indices à jour. Connecté : vérifié et enregistré sous verrou d'après sa partie en
	 * base. Anonyme : vérifié d'après l'état envoyé par son navigateur, rien n'est enregistré.
	 */
	public Hints useJoker(LocalDate date, AuthenticatedUser user, JokerRequest request) {
		Joker joker = request.joker();
		if (user == null) {
			List<JokerUse> uses = anonymousUses(request.jokers());
			jokerHints.checkUsable(date, joker, request.attemptsOrZero(), JokerUse.jokers(uses));
			List<JokerUse> after = new ArrayList<>(uses);
			after.add(JokerUse.paid(joker));
			return jokerHints.hints(date, request.attemptsOrZero(), after);
		}
		DailyGame game = store.useJoker(user.id(), date, joker,
				(attempts, used) -> jokerHints.checkUsable(date, joker, attempts, used));
		return jokerHints.hints(date, game.getAttempts(), store.jokers(game));
	}

	/**
	 * Image d'un joker (PNG). Connecté : seulement s'il l'a pris (403 {@code HINT_LOCKED} sinon). Anonyme : dès que le
	 * palier est atteint selon {@code attempts} (triche acceptée, comme pour le reste de sa partie).
	 */
	public byte[] jokerImage(LocalDate date, AuthenticatedUser user, Joker joker, int attempts) {
		boolean allowed = user == null ? attempts >= joker.unlockAt()
				: store.find(user.id(), date)
					.map(game -> JokerHints.used(store.jokers(game)).contains(joker))
					.orElse(false);
		if (!allowed) {
			throw new ForbiddenException("HINT_LOCKED", "Indice pas encore débloqué");
		}
		return jokerHints.image(date, joker);
	}

	/** Jokers d'un anonyme, sans doublon, au prix du moment. */
	private static List<JokerUse> anonymousUses(List<Joker> jokers) {
		return jokers == null ? List.of() : new LinkedHashSet<>(jokers).stream().map(JokerUse::paid).toList();
	}

	/** {@code attempts} : essais faits selon le client, pour l'événement d'un anonyme (connecté : ceux en base). */
	public GiveUpResponse giveUp(LocalDate date, AuthenticatedUser user, int attempts) {
		if (user != null) {
			store.giveUp(user.id(), date, isArchive(date));
		}
		else {
			events.finished(date, false, attempts, ScoreCalculator.score(false, attempts), false);
		}
		return new GiveUpResponse(GameStatus.GAVE_UP, ScoreCalculator.score(false, 0), DailyMovieRef.of(mystery(date)));
	}

	/**
	 * Rattache au compte la partie anonyme du jour : chaque film est recomparé, la partie s'arrête au film trouvé.
	 * Seulement pour aujourd'hui (les archives sont réservées aux connectés, elles n'ont pas de partie anonyme).
	 */
	public GameState importGame(LocalDate date, AuthenticatedUser user, ImportRequest request) {
		if (!date.equals(calendar.today())) {
			throw new InvalidRequestException("Seule la partie du jour peut être rattachée");
		}
		if (store.find(user.id(), date).isPresent()) {
			throw new ConflictException("GAME_EXISTS", "Une partie de ce jour est déjà enregistrée sur ton compte");
		}
		MovieFacts mystery = mystery(date);
		List<GuessResult> guesses = new ArrayList<>();
		for (long tmdbId : new LinkedHashSet<>(request.guesses())) {
			GuessResult result = compare(tmdbId, mystery);
			guesses.add(result);
			if (result.found()) {
				break;
			}
		}
		return state(store.importGame(user.id(), date, guesses, importedJokers(request.jokers(), guesses.size()),
				request.gaveUp()));
	}

	/** Jokers d'une partie rattachée : seulement ceux que ses essais débloquaient, dans l'ordre, au prix du moment. */
	private static List<JokerUse> importedJokers(List<Joker> jokers, int attempts) {
		List<Joker> kept = new ArrayList<>();
		for (Joker joker : jokers == null ? List.<Joker>of() : new LinkedHashSet<>(jokers)) {
			if (joker.isUnlocked(attempts, kept)) {
				kept.add(joker);
			}
		}
		return kept.stream().map(JokerUse::paid).toList();
	}

	/**
	 * Statistiques globales du jour. Un connecté ne les voit qu'une fois sa partie de ce jour terminée (403
	 * {@code GAME_NOT_FINISHED}) ; pour un anonyme, la page attend la fin de sa partie (aucun film n'y figure).
	 */
	public DailyGlobalStats globalStats(LocalDate date, AuthenticatedUser user) {
		if (user != null && !store.find(user.id(), date).map(DailyGame::isFinished).orElse(false)) {
			throw new ForbiddenException("GAME_NOT_FINISHED", "Termine la partie pour voir les statistiques du jour");
		}
		return globalStats.stats(date);
	}

	private GameState state(DailyGame game) {
		List<GuessResult> newestFirst = new ArrayList<>(store.guesses(game)).reversed();
		DailyMovieRef movie = game.isFinished() ? DailyMovieRef.of(mystery(game.getGameDate())) : null;
		return new GameState(game.getStatus(), newestFirst, game.getAttempts(), game.getScore(), movie);
	}

	/** Une partie commencée après son jour ne compte ni dans la série ni dans les statistiques. */
	private boolean isArchive(LocalDate date) {
		return !date.equals(calendar.today());
	}

	private MovieFacts mystery(LocalDate date) {
		return facts(dailyMovies.movieFor(date).getTmdbId());
	}

	private GuessResult compare(long tmdbId, MovieFacts mystery) {
		MovieFacts guess = facts(tmdbId);
		return new GuessResult(DailyMovieRef.of(guess), comparator.compare(guess, mystery), tmdbId == mystery.id());
	}

	private MovieFacts facts(long tmdbId) {
		return MovieFacts.from(tmdbClient.movieWithCredits(tmdbId), comparator.castSize());
	}
}
