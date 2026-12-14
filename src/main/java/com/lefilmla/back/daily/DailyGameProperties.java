package com.lefilmla.back.daily;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Réglages du jeu « Le film du jour ». {@code zone} est la seule source de vérité pour « aujourd'hui ».
 *
 * @param jobsEnabled rafraîchissement des candidats et tirage à l'avance (coupés en test : TMDB est mocké)
 * @param daysAhead nombre de jours à venir tirés chaque nuit (visibles et modifiables par l'admin)
 * @param noRepeatDays un film joué dans cette période (ou déjà prévu) n'est pas retiré
 * @param maxDrawAttempts candidats vérifiés sur TMDB au plus pour un tirage
 * @param weights poids de chaque catégorie au tirage (une catégorie vide est ignorée)
 */
@ConfigurationProperties("daily")
public record DailyGameProperties(ZoneId zone, LocalDate firstGameDate, boolean jobsEnabled, int daysAhead,
		int noRepeatDays, int maxDrawAttempts, Map<CandidateCategory, Integer> weights, Set<Integer> excludedGenres,
		Candidates candidates) {

	/** Seuils de la liste de candidats (TMDB {@code /discover/movie}). */
	public record Candidates(Popular classic, Popular french, Recent recent) {
	}

	/** Films très connus, triés par nombre de votes. */
	public record Popular(int minVoteCount, int maxPages) {
	}

	/** Films sortis en salle dans {@code region} ces {@code days} derniers jours, les {@code limit} plus populaires. */
	public record Recent(int minVoteCount, int days, int limit, String region) {
	}
}
