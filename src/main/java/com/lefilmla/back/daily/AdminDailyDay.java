package com.lefilmla.back.daily;

import java.time.LocalDate;

/**
 * Un jour du film du jour vu par un admin.
 *
 * @param movie film prévu ; null si pas encore tiré (il le sera quelques jours avant)
 * @param source AUTO (tirage) ou ADMIN (imposé) ; null si pas encore tiré
 * @param stats statistiques globales ; null pour un jour à venir
 */
public record AdminDailyDay(LocalDate date, int number, DailyMovieRef movie, DailyMovieSource source,
		DailyGlobalStats stats) {
}
