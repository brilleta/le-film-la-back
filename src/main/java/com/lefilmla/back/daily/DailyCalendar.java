package com.lefilmla.back.daily;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** « Aujourd'hui » et numéro du jeu, toujours à l'heure de {@code daily.zone} (Paris), jamais à celle du client. */
@Component
public class DailyCalendar {

	private final Clock clock;

	private final DailyGameProperties properties;

	public DailyCalendar(Clock clock, DailyGameProperties properties) {
		this.clock = clock;
		this.properties = properties;
	}

	public LocalDate today() {
		return LocalDate.now(clock.withZone(properties.zone()));
	}

	/** Numéro affiché (« Le film du jour #N ») : 1 pour {@code daily.first-game-date}. */
	public LocalDate firstGameDate() {
		return properties.firstGameDate();
	}

	public int gameNumber(LocalDate date) {
		return Math.toIntExact(ChronoUnit.DAYS.between(properties.firstGameDate(), date) + 1);
	}
}
