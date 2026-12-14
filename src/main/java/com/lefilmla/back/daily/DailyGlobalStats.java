package com.lefilmla.back.daily;

import java.time.LocalDate;
import java.util.SortedMap;

/**
 * Statistiques globales d'un jour (parties terminées le jour même, archives exclues).
 *
 * @param averageGuesses essais moyens des gagnants ; null sans gagnant
 * @param distribution victoires par nombre d'essais
 */
public record DailyGlobalStats(LocalDate date, int played, int won, double winRate, Double averageGuesses,
		SortedMap<Integer, Integer> distribution) {
}
