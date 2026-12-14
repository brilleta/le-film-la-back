package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.exception.InvalidRequestException;
import com.lefilmla.back.exception.NotFoundException;
import com.lefilmla.back.exception.UnauthenticatedException;
import com.lefilmla.back.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DailyDatesTest {

	// 23 h 30 UTC le 14 = 0 h 30 le 15 à Paris
	private final Clock clock = Clock.fixed(Instant.parse("2026-12-14T23:30:00Z"), ZoneOffset.UTC);

	private final DailyGameProperties properties = DailyTestData.properties();

	private final DailyDates dates = new DailyDates(new DailyCalendar(clock, properties), properties);

	private final AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), Role.USER, AiAccess.NONE);

	@Test
	void todayIsTheDateInParis() {
		assertThat(dates.resolve("today", null)).isEqualTo(LocalDate.of(2026, 12, 15));
		assertThat(dates.resolve("2026-12-15", null)).isEqualTo(LocalDate.of(2026, 12, 15));
	}

	@Test
	void anonymousPlayerCannotOpenAnyOtherDate() {
		assertThatThrownBy(() -> dates.resolve("2026-12-14", null)).isInstanceOf(UnauthenticatedException.class);
		assertThatThrownBy(() -> dates.resolve("2026-12-16", null)).isInstanceOf(UnauthenticatedException.class);
	}

	@Test
	void futureDateIsNotFoundEvenWhenLoggedIn() {
		assertThatThrownBy(() -> dates.resolve("2026-12-16", user)).isInstanceOf(NotFoundException.class);
	}

	@Test
	void pastDateBeforeTheFirstGameIsNotFound() {
		// premier jeu le 15 dans les réglages de test
		assertThatThrownBy(() -> dates.resolve("2026-12-14", user)).isInstanceOf(NotFoundException.class);
	}

	@Test
	void invalidDateIsRejected() {
		assertThatThrownBy(() -> dates.resolve("hier", user)).isInstanceOf(InvalidRequestException.class);
	}

	@Test
	void numberStartsAtOneOnTheFirstGameDate() {
		DailyCalendar calendar = new DailyCalendar(clock, properties);
		assertThat(calendar.gameNumber(LocalDate.of(2026, 12, 15))).isEqualTo(1);
		assertThat(calendar.gameNumber(LocalDate.of(2027, 1, 14))).isEqualTo(31);
	}
}
