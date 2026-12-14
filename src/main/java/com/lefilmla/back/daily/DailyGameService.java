package com.lefilmla.back.daily;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.ForbiddenException;
import com.lefilmla.back.exception.InvalidRequestException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Partie du film du jour. Toute comparaison se fait ici : le front ne reçoit l'identifiant, le titre et l'affiche du
 * film mystère qu'une fois la partie gagnée ou abandonnée.
 */
@Service
public class DailyGameService {

	static final int MAX_QUERY_LENGTH = 100;

	static final int SEARCH_LIMIT = 10;

	private final DailyMovieService dailyMovies;

	private final TmdbClient tmdbClient;

	private final MovieComparator comparator;

	private final DailyCalendar calendar;

	private final HintProperties hintProperties;

	private final PosterBlurrer posterBlurrer;

	public DailyGameService(DailyMovieService dailyMovies, TmdbClient tmdbClient, MovieComparator comparator,
			DailyCalendar calendar, HintProperties hintProperties, PosterBlurrer posterBlurrer) {
		this.dailyMovies = dailyMovies;
		this.tmdbClient = tmdbClient;
		this.comparator = comparator;
		this.calendar = calendar;
		this.hintProperties = hintProperties;
		this.posterBlurrer = posterBlurrer;
	}

	/** {@code attempts} : essais déjà faits (envoyé par le client pour un anonyme). */
	public DailyGameInfo info(LocalDate date, int attempts) {
		return new DailyGameInfo(calendar.gameNumber(date), date, hints(date, attempts));
	}

	/** Indices débloqués après {@code attempts} essais ; le slogan n'est calculé (appel TMDB) qu'une fois débloqué. */
	Hints hints(LocalDate date, int attempts) {
		String tagline = attempts >= hintProperties.taglineAt()
				? TaglineHint.of(tmdbClient.movieWithCredits(dailyMovies.movieFor(date).getTmdbId()),
						comparator.castSize())
				: null;
		return new Hints(tagline, hintProperties.posterLevel(attempts), hintProperties.nextHintAt(attempts));
	}

	/** Affiche floutée du film du jour ; 403 {@code HINT_LOCKED} si le palier n'est pas atteint. */
	public byte[] poster(LocalDate date, int level, int attempts) {
		if (level < 1 || level > 2) {
			throw new InvalidRequestException("Niveau d'affiche : 1 ou 2");
		}
		if (hintProperties.posterLevel(attempts) < level) {
			throw new ForbiddenException("HINT_LOCKED", "Indice pas encore débloqué");
		}
		JsonNode mystery = tmdbClient.movieWithCredits(dailyMovies.movieFor(date).getTmdbId());
		return posterBlurrer.blurred(mystery.path("poster_path").asString(""), hintProperties.posterWidth(level));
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

	/** Essai d'un joueur anonyme : l'état de sa partie ({@code previousGuesses}) vient de son navigateur. */
	public GuessResponse guess(LocalDate date, GuessRequest request) {
		long tmdbId = request.tmdbId();
		Set<Long> previous = new HashSet<>(request.previousGuesses() == null ? List.of() : request.previousGuesses());
		if (previous.contains(tmdbId)) {
			throw new ConflictException("ALREADY_GUESSED", "Ce film a déjà été proposé");
		}
		long mysteryId = dailyMovies.movieFor(date).getTmdbId();
		if (previous.contains(mysteryId)) {
			throw new ConflictException("GAME_FINISHED", "La partie est déjà terminée");
		}
		MovieFacts mystery = facts(mysteryId);
		MovieFacts guess = facts(tmdbId);
		boolean found = tmdbId == mysteryId;
		int attempts = previous.size() + 1;
		GuessResult result = new GuessResult(DailyMovieRef.of(guess), comparator.compare(guess, mystery), found);
		return new GuessResponse(result, attempts, hints(date, attempts), found ? GameStatus.WON : GameStatus.IN_PROGRESS,
				found ? ScoreCalculator.score(true, attempts) : null, found ? DailyMovieRef.of(mystery) : null);
	}

	public GiveUpResponse giveUp(LocalDate date) {
		MovieFacts mystery = facts(dailyMovies.movieFor(date).getTmdbId());
		return new GiveUpResponse(GameStatus.GAVE_UP, ScoreCalculator.score(false, 0), DailyMovieRef.of(mystery));
	}

	private MovieFacts facts(long tmdbId) {
		return MovieFacts.from(tmdbClient.movieWithCredits(tmdbId), comparator.castSize());
	}
}
