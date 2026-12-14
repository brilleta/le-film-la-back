package com.lefilmla.back.daily;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâches du film du jour : candidats chaque semaine, tirage des jours à venir chaque nuit (l'admin voit ce qui est
 * prévu), et les deux au démarrage, hors du thread principal (le démarrage n'attend pas TMDB).
 */
@Component
@ConditionalOnBooleanProperty("daily.jobs-enabled")
public class DailyJobs {

	private static final Logger log = LoggerFactory.getLogger(DailyJobs.class);

	private final DailyCandidateRefresher refresher;

	private final DailyCandidateRepository candidates;

	private final DailyMovieService movies;

	public DailyJobs(DailyCandidateRefresher refresher, DailyCandidateRepository candidates, DailyMovieService movies) {
		this.refresher = refresher;
		this.candidates = candidates;
		this.movies = movies;
	}

	@Async
	@EventListener(ApplicationReadyEvent.class)
	public void onStartup() {
		if (candidates.count() == 0) {
			refreshCandidates();
		}
		movies.prepareUpcoming();
	}

	@Scheduled(cron = "${daily.refresh-cron}", zone = "${daily.zone}")
	public void refreshCandidates() {
		try {
			refresher.refresh();
		}
		catch (RuntimeException ex) {
			// La liste précédente reste en place ; nouvel essai au prochain passage ou au redémarrage
			log.warn("Film du jour : rafraîchissement des candidats impossible ({})", ex.getMessage());
		}
	}

	@Scheduled(cron = "${daily.prepare-cron}", zone = "${daily.zone}")
	public void prepareUpcoming() {
		movies.prepareUpcoming();
	}
}
