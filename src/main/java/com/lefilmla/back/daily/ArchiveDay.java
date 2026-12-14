package com.lefilmla.back.daily;

import java.time.LocalDate;

/**
 * Un jour de jeu vu par le joueur, pour la page des archives. Aucun film : le film d'un jour joué est révélé en
 * ouvrant ce jour, comme pendant la partie.
 *
 * @param status null si le joueur n'a pas joué ce jour-là
 * @param archive partie commencée après son jour (hors série et statistiques)
 */
public record ArchiveDay(LocalDate date, int number, GameStatus status, int attempts, Integer score,
		boolean archive) {
}
