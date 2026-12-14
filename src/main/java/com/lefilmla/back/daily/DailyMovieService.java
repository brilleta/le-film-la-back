package com.lefilmla.back.daily;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.InvalidRequestException;
import com.lefilmla.back.exception.TmdbNotFoundException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Film du jour : lu dans {@code daily_movie}, ou tiré à la volée si la date n'a pas encore de film (job raté).
 * Le tirage choisit une catégorie selon les poids configurés puis un candidat au hasard, en excluant les films
 * joués ou prévus depuis {@code no-repeat-days} jours. Pas de « hash de la date » : une mise à jour de la liste
 * changerait tous les films à venir et permettrait les répétitions.
 */
@Service
public class DailyMovieService {

	private static final Logger log = LoggerFactory.getLogger(DailyMovieService.class);

	private final DailyMovieRepository movies;

	private final DailyCandidateRepository candidates;

	private final TmdbClient tmdbClient;

	private final DailyGameProperties properties;

	private final DailyCalendar calendar;

	private final Clock clock;

	private final RandomGenerator random;

	@Autowired
	public DailyMovieService(DailyMovieRepository movies, DailyCandidateRepository candidates, TmdbClient tmdbClient,
			DailyGameProperties properties, DailyCalendar calendar, Clock clock) {
		this(movies, candidates, tmdbClient, properties, calendar, clock, new Random());
	}

	DailyMovieService(DailyMovieRepository movies, DailyCandidateRepository candidates, TmdbClient tmdbClient,
			DailyGameProperties properties, DailyCalendar calendar, Clock clock, RandomGenerator random) {
		this.movies = movies;
		this.candidates = candidates;
		this.tmdbClient = tmdbClient;
		this.properties = properties;
		this.calendar = calendar;
		this.clock = clock;
		this.random = random;
	}

	/** Film de cette date, tiré si besoin ; le même pour tous, même en cas de tirages concurrents. */
	public DailyMovie movieFor(LocalDate date) {
		return movies.findById(date).orElseGet(() -> draw(date));
	}

	/** Tire les films d'aujourd'hui et des {@code days-ahead} jours suivants qui n'en ont pas encore. */
	public void prepareUpcoming() {
		LocalDate today = calendar.today();
		for (int day = 0; day <= properties.daysAhead(); day++) {
			LocalDate date = today.plusDays(day);
			try {
				movieFor(date);
			}
			catch (RuntimeException ex) {
				// Un jour raté sera tiré à la volée par la première requête
				log.warn("Film du jour : tirage du {} impossible ({})", date, ex.getMessage());
			}
		}
	}

	private DailyMovie draw(LocalDate date) {
		Map<CandidateCategory, List<Long>> playable = new EnumMap<>(CandidateCategory.class);
		LocalDate since = date.minusDays(properties.noRepeatDays());
		for (CandidateCategory category : CandidateCategory.values()) {
			playable.put(category, new ArrayList<>(candidates.findPlayable(category, since)));
		}
		for (int attempt = 0; attempt < properties.maxDrawAttempts(); attempt++) {
			CandidateCategory category = pickCategory(properties.weights(), playable, random);
			if (category == null) {
				break;
			}
			List<Long> pool = playable.get(category);
			long tmdbId = pool.remove(random.nextInt(pool.size()));
			if (isEligible(tmdbId)) {
				if (movies.insertIfAbsent(date, tmdbId, DailyMovieSource.AUTO.name(), clock.instant(), null) == 1) {
					log.info("Film du jour : {} tiré pour le {} ({})", tmdbId, date, category);
				}
				// Perdu face à un tirage concurrent : on relit le film du gagnant
				return movies.findById(date).orElseThrow();
			}
			// Il ne repassera pas avant le prochain rafraîchissement
			candidates.deleteById(tmdbId);
			log.info("Film du jour : candidat {} écarté (adulte, documentaire, ou sans affiche, casting ou réalisateur)",
					tmdbId);
		}
		throw new DailyMovieUnavailableException("Aucun film du jour disponible pour le " + date);
	}

	/** Film imposé par un admin à une date future ; 400 s'il n'est pas jouable (pas d'affiche, de casting…). */
	public void force(LocalDate date, long tmdbId, UUID admin) {
		requireFuture(date);
		if (!isEligible(tmdbId)) {
			throw new InvalidRequestException(
					"Film injouable : adulte, genre exclu, ou sans affiche, casting ou réalisateur sur TMDB");
		}
		movies.force(date, tmdbId, clock.instant(), admin);
		log.info("Film du jour : {} imposé pour le {} par l'admin {}", tmdbId, date, admin);
	}

	/** Rend une date future au tirage automatique : le film prévu est retiré et un autre est tiré aussitôt. */
	@Transactional
	public DailyMovie resetToAuto(LocalDate date) {
		requireFuture(date);
		movies.deleteById(date);
		movies.flush();
		return draw(date);
	}

	/** Aujourd'hui et les jours passés sont figés : des joueurs ont déjà comparé leurs essais à ce film. */
	private void requireFuture(LocalDate date) {
		if (!date.isAfter(calendar.today())) {
			throw new ConflictException("DATE_LOCKED", "Le film d'aujourd'hui ou d'un jour passé ne peut plus changer");
		}
	}

	private boolean isEligible(long tmdbId) {
		try {
			return MovieEligibility.isEligible(tmdbClient.movieWithCredits(tmdbId), properties.excludedGenres());
		}
		catch (TmdbNotFoundException ex) {
			return false;
		}
	}

	/**
	 * Catégorie tirée au hasard selon les poids, parmi celles qui ont encore des candidats (les poids des autres
	 * sont redistribués) ; null si aucune.
	 */
	static CandidateCategory pickCategory(Map<CandidateCategory, Integer> weights,
			Map<CandidateCategory, List<Long>> playable, RandomGenerator random) {
		int total = 0;
		for (CandidateCategory category : CandidateCategory.values()) {
			total += weightOf(category, weights, playable);
		}
		if (total == 0) {
			return null;
		}
		int roll = random.nextInt(total);
		for (CandidateCategory category : CandidateCategory.values()) {
			roll -= weightOf(category, weights, playable);
			if (roll < 0) {
				return category;
			}
		}
		throw new IllegalStateException("inatteignable");
	}

	private static int weightOf(CandidateCategory category, Map<CandidateCategory, Integer> weights,
			Map<CandidateCategory, List<Long>> playable) {
		List<Long> pool = playable.get(category);
		return pool == null || pool.isEmpty() ? 0 : Math.max(0, weights.getOrDefault(category, 0));
	}
}
