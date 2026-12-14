package com.lefilmla.back.daily;

/** Abandon : le film du jour est révélé, score 0. */
public record GiveUpResponse(GameStatus status, int score, DailyMovieRef movie) {
}
