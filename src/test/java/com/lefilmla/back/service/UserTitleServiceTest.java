package com.lefilmla.back.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.dto.UserTitleRequest;
import com.lefilmla.back.dto.UserTitleResponse;
import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import com.lefilmla.back.events.titles.UserTitleEventPublisher;
import com.lefilmla.back.events.titles.UserTitleEventType;
import com.lefilmla.back.exception.InvalidRequestException;
import com.lefilmla.back.exception.UnauthenticatedException;
import com.lefilmla.back.repository.UserTitleRepository;
import com.lefilmla.back.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class UserTitleServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

	private final UserTitleRepository repository = mock(UserTitleRepository.class);

	private final MovieService movieService = mock(MovieService.class);

	private final UserTitleEventPublisher events = mock(UserTitleEventPublisher.class);

	private final UserTitleService service = new UserTitleService(repository, movieService, events,
			Clock.fixed(NOW, ZoneOffset.UTC));

	private final AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), Role.USER, AiAccess.NONE);

	@BeforeEach
	void tmdb() {
		when(movieService.details(TitleType.MOVIE, 550)).thenReturn(JsonMapper.builder().build().readTree("""
				{"id":550,"title":"Fight Club","poster_path":"/fc.jpg","release_date":"1999-10-15"}
				"""));
		when(movieService.details(TitleType.TV, 1399)).thenReturn(JsonMapper.builder().build().readTree("""
				{"id":1399,"name":"Game of Thrones","poster_path":null,"first_air_date":""}
				"""));
	}

	private UserTitle existing(UserTitleStatus status, Integer halfStars, String review) {
		UserTitle entry = new UserTitle(principal.id(), TitleType.MOVIE, 550, NOW.minusSeconds(3600));
		entry.apply(status, halfStars, review, NOW.minusSeconds(3600));
		when(repository.findByUserIdAndMediaTypeAndTmdbId(principal.id(), TitleType.MOVIE, 550))
			.thenReturn(Optional.of(entry));
		return entry;
	}

	@Test
	void addingATitleCopiesTmdbDataAndPublishesAdded() {
		UserTitleResponse response = service.save(principal, TitleType.MOVIE, 550,
				new UserTitleRequest(UserTitleStatus.WANT_TO_WATCH, null, null));

		assertThat(response.type()).isEqualTo("movie");
		assertThat(response.title()).isEqualTo("Fight Club");
		assertThat(response.posterPath()).isEqualTo("/fc.jpg");
		assertThat(response.releaseDate()).isEqualTo("1999-10-15");
		assertThat(response.addedAt()).isEqualTo(NOW);
		assertThat(response.watchedAt()).isNull();
		verify(events).saved(eq(UserTitleEventType.ADDED), any(), eq(null), eq(NOW));
	}

	@Test
	void tvTitleUsesNameAndKeepsMissingValuesNull() {
		UserTitleResponse response = service.save(principal, TitleType.TV, 1399,
				new UserTitleRequest(UserTitleStatus.WATCHED, 4.5, "  Culte.  "));

		assertThat(response.type()).isEqualTo("tv");
		assertThat(response.title()).isEqualTo("Game of Thrones");
		assertThat(response.posterPath()).isNull();
		assertThat(response.releaseDate()).isNull();
		assertThat(response.rating()).isEqualTo(4.5);
		assertThat(response.review()).isEqualTo("Culte.");
		assertThat(response.watchedAt()).isEqualTo(NOW);
	}

	@Test
	void markingAsWatchedPublishesUpdatedWithPreviousStatus() {
		existing(UserTitleStatus.WANT_TO_WATCH, null, null);

		UserTitleResponse response = service.save(principal, TitleType.MOVIE, 550,
				new UserTitleRequest(UserTitleStatus.WATCHED, null, null));

		assertThat(response.status()).isEqualTo(UserTitleStatus.WATCHED);
		assertThat(response.watchedAt()).isEqualTo(NOW);
		assertThat(response.updatedAt()).isEqualTo(NOW);
		verify(events).saved(eq(UserTitleEventType.UPDATED), any(), eq(UserTitleStatus.WANT_TO_WATCH), eq(NOW));
	}

	@Test
	void unchangedEntryPublishesNothingAndKeepsDates() {
		existing(UserTitleStatus.WATCHED, 8, "Bien");

		UserTitleResponse response = service.save(principal, TitleType.MOVIE, 550,
				new UserTitleRequest(UserTitleStatus.WATCHED, 4.0, "Bien"));

		assertThat(response.updatedAt()).isEqualTo(NOW.minusSeconds(3600));
		assertThat(response.watchedAt()).isEqualTo(NOW.minusSeconds(3600));
		verifyNoInteractions(events);
	}

	@Test
	void backToWantToWatchClearsWatchedDate() {
		existing(UserTitleStatus.WATCHED, null, null);

		UserTitleResponse response = service.save(principal, TitleType.MOVIE, 550,
				new UserTitleRequest(UserTitleStatus.WANT_TO_WATCH, null, null));

		assertThat(response.watchedAt()).isNull();
	}

	@Test
	void ratingAndReviewAreReservedToWatchedTitles() {
		assertThatThrownBy(() -> service.save(principal, TitleType.MOVIE, 550,
				new UserTitleRequest(UserTitleStatus.WANT_TO_WATCH, 3.0, null)))
			.isInstanceOf(InvalidRequestException.class)
			.hasMessage("La note et la review sont réservées aux titres vus");
		assertThatThrownBy(() -> service.save(principal, TitleType.MOVIE, 550,
				new UserTitleRequest(UserTitleStatus.WANT_TO_WATCH, null, "Hâte !")))
			.isInstanceOf(InvalidRequestException.class);
		verifyNoInteractions(events);
	}

	@Test
	void blankReviewIsStoredAsNothing() {
		UserTitleResponse response = service.save(principal, TitleType.MOVIE, 550,
				new UserTitleRequest(UserTitleStatus.WANT_TO_WATCH, null, "   "));

		assertThat(response.review()).isNull();
	}

	@Test
	void ratingMustBeAHalfStarBetweenHalfAndFive() {
		assertThat(UserTitleService.halfStars(0.5)).isEqualTo(1);
		assertThat(UserTitleService.halfStars(5.0)).isEqualTo(10);
		assertThat(UserTitleService.halfStars(null)).isNull();
		for (double invalid : new double[] { 0, 0.3, 5.5, -1, 2.25 }) {
			assertThatThrownBy(() -> UserTitleService.halfStars(invalid)).isInstanceOf(InvalidRequestException.class)
				.hasMessage("La note doit aller de 0,5 à 5 par demi-étoile");
		}
	}

	@Test
	void removingPublishesRemovedOnlyWhenTheTitleWasThere() {
		UserTitle entry = existing(UserTitleStatus.WATCHED, null, null);

		service.remove(principal, TitleType.MOVIE, 550);
		service.remove(principal, TitleType.TV, 1399);

		verify(repository).delete(entry);
		verify(events).removed(entry, NOW);
		verify(events, never()).removed(any(), eq(NOW.plusSeconds(1)));
	}

	@Test
	void anonymousIsRejected() {
		assertThatThrownBy(() -> service.list(null, null)).isInstanceOf(UnauthenticatedException.class);
	}
}
