package com.lefilmla.back.daily;

import com.lefilmla.back.exception.InvalidRequestException;
import com.lefilmla.back.exception.NotFoundException;
import com.lefilmla.back.exception.UnauthenticatedException;
import com.lefilmla.back.security.AuthenticatedUser;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;

/**
 * Date de jeu demandée dans l'URL ({@code today} ou {@code AAAA-MM-JJ}) et droit d'y jouer : aujourd'hui pour tous ;
 * les jours passés (archives) seulement connecté, sinon 401 ; jamais une date future ni d'avant le jeu n°1 (404).
 */
@Component
public class DailyDates {

	public static final String TODAY = "today";

	private final DailyCalendar calendar;

	private final DailyGameProperties properties;

	public DailyDates(DailyCalendar calendar, DailyGameProperties properties) {
		this.calendar = calendar;
		this.properties = properties;
	}

	/** {@code user} : null pour un visiteur anonyme. */
	public LocalDate resolve(String raw, AuthenticatedUser user) {
		LocalDate today = calendar.today();
		LocalDate date = TODAY.equals(raw) ? today : parse(raw);
		// Un anonyme n'apprend rien d'une autre date que celle du jour, pas même si elle existe
		if (!date.equals(today) && user == null) {
			throw new UnauthenticatedException();
		}
		if (date.isAfter(today) || date.isBefore(properties.firstGameDate())) {
			throw new NotFoundException("Pas de film du jour à cette date");
		}
		return date;
	}

	private static LocalDate parse(String raw) {
		try {
			return LocalDate.parse(raw);
		}
		catch (DateTimeParseException ex) {
			throw new InvalidRequestException("Date invalide : AAAA-MM-JJ ou today");
		}
	}
}
