package com.lefilmla.back.daily;

import java.time.LocalDate;

/**
 * Jeu d'une date : numéro affiché, date de Paris (le front ne se fie pas à son horloge) et indices débloqués selon le
 * nombre d'essais.
 */
public record DailyGameInfo(int number, LocalDate date, Hints hints) {
}
