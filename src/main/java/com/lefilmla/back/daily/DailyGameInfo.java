package com.lefilmla.back.daily;

import java.time.LocalDate;

/** Jeu d'une date : numéro affiché et date de Paris (le front ne se fie pas à son horloge). */
public record DailyGameInfo(int number, LocalDate date) {
}
