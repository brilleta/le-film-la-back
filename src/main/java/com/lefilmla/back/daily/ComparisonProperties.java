package com.lefilmla.back.daily;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Seuils des critères numériques du jeu : CORRECT si l'écart est au plus {@code *Correct}, PARTIAL s'il est au plus
 * {@code *Partial}. L'année n'est CORRECT qu'à l'identique.
 *
 * @param castSize acteurs comparés (les premiers du générique)
 * @param revenueCorrect écart relatif au box-office du film mystère (0,10 = 10 %)
 */
@ConfigurationProperties("daily.compare")
public record ComparisonProperties(int castSize, int yearPartial, int runtimeCorrect, int runtimePartial,
		double ratingCorrect, double ratingPartial, double revenueCorrect, double revenuePartial) {
}
