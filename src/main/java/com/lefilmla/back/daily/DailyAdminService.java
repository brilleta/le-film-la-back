package com.lefilmla.back.daily;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.exception.TmdbNotFoundException;
import com.lefilmla.back.exception.UpstreamException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Programme du film du jour pour l'admin : jours à venir (modifiables) et jours passés avec leurs stats. */
@Service
public class DailyAdminService {

	static final int DAYS = 30;

	private final DailyMovieRepository movies;

	private final DailyMovieService dailyMovies;

	private final DailyGlobalStatsService globalStats;

	private final DailyCalendar calendar;

	private final TmdbClient tmdbClient;

	private final ComparisonProperties comparison;

	public DailyAdminService(DailyMovieRepository movies, DailyMovieService dailyMovies,
			DailyGlobalStatsService globalStats, DailyCalendar calendar, TmdbClient tmdbClient,
			ComparisonProperties comparison) {
		this.movies = movies;
		this.dailyMovies = dailyMovies;
		this.globalStats = globalStats;
		this.calendar = calendar;
		this.tmdbClient = tmdbClient;
		this.comparison = comparison;
	}

	/** Les {@value #DAYS} prochains jours et les {@value #DAYS} derniers (aujourd'hui compris, pas avant le jour 1). */
	public AdminDailyOverview overview() {
		LocalDate today = calendar.today();
		LocalDate first = calendar.firstGameDate();
		LocalDate from = today.minusDays(DAYS - 1).isBefore(first) ? first : today.minusDays(DAYS - 1);
		Map<LocalDate, DailyMovie> planned = movies.findByGameDateBetweenOrderByGameDate(from, today.plusDays(DAYS))
			.stream()
			.collect(Collectors.toMap(DailyMovie::getGameDate, Function.identity()));
		Map<LocalDate, DailyGlobalStats> stats = globalStats.stats(from, today);

		List<AdminDailyDay> upcoming = new ArrayList<>();
		for (LocalDate date = today.plusDays(1); !date.isAfter(today.plusDays(DAYS)); date = date.plusDays(1)) {
			upcoming.add(day(date, planned.get(date), null));
		}
		List<AdminDailyDay> past = new ArrayList<>();
		for (LocalDate date = today; !date.isBefore(from); date = date.minusDays(1)) {
			DailyGlobalStats dayStats = stats.get(date);
			past.add(day(date, planned.get(date),
					dayStats != null ? dayStats : new DailyGlobalStats(date, 0, 0, 0, null, new TreeMap<>())));
		}
		return new AdminDailyOverview(today, first, upcoming, past);
	}

	public AdminDailyDay force(LocalDate date, long tmdbId, UUID admin) {
		dailyMovies.force(date, tmdbId, admin);
		return day(date, movies.findById(date).orElseThrow(), null);
	}

	public AdminDailyDay resetToAuto(LocalDate date) {
		return day(date, dailyMovies.resetToAuto(date), null);
	}

	private AdminDailyDay day(LocalDate date, DailyMovie movie, DailyGlobalStats stats) {
		int number = date.isBefore(calendar.firstGameDate()) ? 0 : calendar.gameNumber(date);
		return movie == null ? new AdminDailyDay(date, number, null, null, stats)
				: new AdminDailyDay(date, number, ref(movie.getTmdbId()), movie.getSource(), stats);
	}

	/** Titre, année et affiche depuis TMDB (en cache) ; l'identifiant seul si TMDB ne répond pas. */
	private DailyMovieRef ref(long tmdbId) {
		try {
			return DailyMovieRef.of(MovieFacts.from(tmdbClient.movieWithCredits(tmdbId), comparison.castSize()));
		}
		catch (TmdbNotFoundException | UpstreamException ex) {
			return new DailyMovieRef(tmdbId, null, null, null);
		}
	}
}
