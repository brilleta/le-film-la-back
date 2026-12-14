package com.lefilmla.back.daily;

import java.time.LocalDate;
import java.util.List;

/**
 * Programme du film du jour pour l'admin.
 *
 * @param upcoming les jours à venir, à partir de demain, dans l'ordre
 * @param past aujourd'hui et les jours passés, du plus récent au plus ancien
 */
public record AdminDailyOverview(LocalDate today, LocalDate firstGameDate, List<AdminDailyDay> upcoming,
		List<AdminDailyDay> past) {
}
