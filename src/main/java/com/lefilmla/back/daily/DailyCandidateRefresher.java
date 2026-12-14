package com.lefilmla.back.daily;

import com.lefilmla.back.client.TmdbClient;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Remplit {@code daily_candidate} depuis TMDB {@code /discover/movie}. Tout est lu avant d'écrire : une panne de
 * TMDB en cours de route laisse l'ancienne liste intacte. Un film présent dans plusieurs listes garde la catégorie
 * la plus précise (films du moment, puis français, puis classiques). Réalisateur, affiche et casting sont vérifiés
 * au tirage ({@link MovieEligibility}) : les vérifier ici coûterait un appel TMDB par candidat chaque semaine.
 */
@Service
public class DailyCandidateRefresher {

	private static final Logger log = LoggerFactory.getLogger(DailyCandidateRefresher.class);

	/** TMDB refuse les pages au-delà de 500. */
	private static final int TMDB_MAX_PAGE = 500;

	private final TmdbClient tmdbClient;

	private final DailyCandidateRepository repository;

	private final DailyGameProperties properties;

	private final DailyCalendar calendar;

	private final TransactionTemplate transaction;

	private final Clock clock;

	public DailyCandidateRefresher(TmdbClient tmdbClient, DailyCandidateRepository repository,
			DailyGameProperties properties, DailyCalendar calendar, TransactionTemplate transaction, Clock clock) {
		this.tmdbClient = tmdbClient;
		this.repository = repository;
		this.properties = properties;
		this.calendar = calendar;
		this.transaction = transaction;
		this.clock = clock;
	}

	/** Remplace la liste de candidats ; renvoie le nombre de candidats par catégorie. */
	public Map<CandidateCategory, Long> refresh() {
		Map<Long, CandidateCategory> candidates = fetch();
		if (candidates.isEmpty()) {
			// TMDB qui ne renvoie rien ne doit pas vider la liste et bloquer le tirage
			log.warn("Film du jour : TMDB n'a renvoyé aucun candidat, liste conservée");
			return Map.of();
		}
		Instant now = clock.instant();
		transaction.executeWithoutResult(status -> {
			repository.saveAll(candidates.entrySet()
				.stream()
				.map(entry -> new DailyCandidate(entry.getKey(), entry.getValue(), now))
				.toList());
			repository.deleteRefreshedBefore(now);
		});
		Map<CandidateCategory, Long> counts = candidates.values()
			.stream()
			.collect(Collectors.groupingBy(category -> category, Collectors.counting()));
		log.info("Film du jour : candidats rafraîchis {}", counts);
		return counts;
	}

	/** Candidats par identifiant TMDB, dans l'ordre de priorité des catégories. */
	Map<Long, CandidateCategory> fetch() {
		Map<Long, CandidateCategory> candidates = new LinkedHashMap<>();
		DailyGameProperties.Recent recent = properties.candidates().recent();
		collect(candidates, CandidateCategory.RECENT, recentFilters(recent), Integer.MAX_VALUE, recent.limit());
		DailyGameProperties.Popular french = properties.candidates().french();
		collect(candidates, CandidateCategory.FRENCH,
				popularFilters(french.minVoteCount(), Map.of("with_original_language", "fr")), french.maxPages(),
				Integer.MAX_VALUE);
		DailyGameProperties.Popular classic = properties.candidates().classic();
		collect(candidates, CandidateCategory.CLASSIC, popularFilters(classic.minVoteCount(), Map.of()),
				classic.maxPages(), Integer.MAX_VALUE);
		return candidates;
	}

	private void collect(Map<Long, CandidateCategory> candidates, CandidateCategory category,
			Map<String, String> filters, int maxPages, int limit) {
		int found = 0;
		int totalPages = 1;
		for (int page = 1; page <= Math.min(Math.min(maxPages, totalPages), TMDB_MAX_PAGE) && found < limit; page++) {
			JsonNode response = tmdbClient.discoverMovies(filters, page);
			totalPages = response.path("total_pages").asInt(0);
			for (JsonNode movie : response.path("results")) {
				if (found >= limit) {
					break;
				}
				if (isExcluded(movie)) {
					continue;
				}
				found++;
				candidates.putIfAbsent(movie.path("id").asLong(), category);
			}
		}
	}

	/** Premier filtre sur les résultats de discover (le reste est vérifié sur les détails au tirage). */
	private boolean isExcluded(JsonNode movie) {
		if (movie.path("id").asLong(0) <= 0 || movie.path("adult").asBoolean(false)
				|| movie.path("poster_path").asString("").isBlank()) {
			return true;
		}
		for (JsonNode genre : movie.path("genre_ids")) {
			if (properties.excludedGenres().contains(genre.asInt())) {
				return true;
			}
		}
		return false;
	}

	private Map<String, String> popularFilters(int minVoteCount, Map<String, String> extra) {
		Map<String, String> filters = new LinkedHashMap<>(commonFilters());
		filters.put("sort_by", "vote_count.desc");
		filters.put("vote_count.gte", String.valueOf(minVoteCount));
		filters.putAll(extra);
		return filters;
	}

	/** Sortis en salle (type 3) dans la région ces derniers jours, les plus populaires d'abord. */
	private Map<String, String> recentFilters(DailyGameProperties.Recent recent) {
		LocalDate today = calendar.today();
		Map<String, String> filters = new LinkedHashMap<>(commonFilters());
		filters.put("sort_by", "popularity.desc");
		filters.put("vote_count.gte", String.valueOf(recent.minVoteCount()));
		filters.put("region", recent.region());
		filters.put("with_release_type", "3");
		filters.put("release_date.gte", today.minusDays(recent.days()).toString());
		filters.put("release_date.lte", today.toString());
		return filters;
	}

	private Map<String, String> commonFilters() {
		Map<String, String> filters = new LinkedHashMap<>();
		filters.put("include_adult", "false");
		filters.put("include_video", "false");
		if (!properties.excludedGenres().isEmpty()) {
			filters.put("without_genres",
					properties.excludedGenres().stream().map(String::valueOf).collect(Collectors.joining("|")));
		}
		return filters;
	}
}
