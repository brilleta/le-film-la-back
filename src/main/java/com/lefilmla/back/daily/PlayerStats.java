package com.lefilmla.back.daily;

import java.util.SortedMap;

/**
 * Statistiques d'un joueur connecté, parties jouées le jour même seulement (les archives ne comptent pas).
 *
 * @param winRate entre 0 et 1
 * @param currentStreak jours consécutifs gagnés jusqu'à aujourd'hui (ou hier si la partie du jour n'est pas finie)
 * @param distribution nombre de victoires par nombre d'essais
 */
public record PlayerStats(int played, int won, double winRate, int currentStreak, int bestStreak,
		SortedMap<Integer, Integer> distribution) {
}
