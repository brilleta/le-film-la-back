package com.lefilmla.back.daily;

/**
 * Réponse à un essai. {@code score} et {@code movie} (le film du jour) ne sont renseignés qu'une fois la partie
 * gagnée : avant, rien dans la réponse ne désigne le film mystère. {@code hints} : indices débloqués après cet essai.
 */
public record GuessResponse(GuessResult guess, int attempts, Hints hints, GameStatus status, Integer score,
		DailyMovieRef movie) {
}
