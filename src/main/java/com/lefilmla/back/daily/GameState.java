package com.lefilmla.back.daily;

import java.util.List;

/**
 * Partie d'un joueur connecté, telle que le back l'a enregistrée. {@code movie} n'est donné qu'une fois la partie
 * terminée.
 *
 * @param guesses essais, du plus récent au plus ancien
 */
public record GameState(GameStatus status, List<GuessResult> guesses, int attempts, Integer score,
		DailyMovieRef movie) {
}
