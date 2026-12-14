package com.lefilmla.back.daily;

import java.time.LocalDate;
import java.util.List;

/**
 * Jours de jeu d'une période, du plus récent au plus ancien.
 *
 * @param firstGameDate premier jour du jeu : rien à demander avant
 */
public record ArchivePage(List<ArchiveDay> days, LocalDate firstGameDate) {
}
