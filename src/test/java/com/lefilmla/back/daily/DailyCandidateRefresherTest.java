package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lefilmla.back.client.TmdbClient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

class DailyCandidateRefresherTest {

	private final TmdbClient tmdbClient = mock(TmdbClient.class);

	private final DailyCandidateRepository repository = mock(DailyCandidateRepository.class);

	private final TransactionTemplate transaction = mock(TransactionTemplate.class);

	// 2026-12-14 à 23 h 30 UTC = le 15 à Paris
	private final Clock clock = Clock.fixed(Instant.parse("2026-12-14T23:30:00Z"), ZoneOffset.UTC);

	private final DailyGameProperties properties = DailyTestData.properties();

	private final DailyCandidateRefresher refresher = new DailyCandidateRefresher(tmdbClient, repository, properties,
			new DailyCalendar(clock, properties), transaction, clock);

	private static JsonNode page(int totalPages, String results) {
		return DailyTestData.JSON.readTree("{\"total_pages\":%d,\"results\":[%s]}".formatted(totalPages, results));
	}

	private static String movie(long id) {
		return "{\"id\":%d,\"poster_path\":\"/p.jpg\",\"genre_ids\":[18]}".formatted(id);
	}

	private void discover(String key, String value, int page, JsonNode response) {
		when(tmdbClient.discoverMovies(argThat(filters -> filters != null && value.equals(filters.get(key))), eq(page)))
			.thenReturn(response);
	}

	@Test
	void recentThenFrenchThenClassicWithPriorityToTheMostPreciseCategory() {
		when(tmdbClient.discoverMovies(any(), anyInt())).thenReturn(page(0, ""));
		discover("with_release_type", "3", 1, page(1, movie(1) + "," + movie(2)));
		discover("with_original_language", "fr", 1, page(1, movie(2) + "," + movie(3)));
		discover("vote_count.gte", "5000", 1, page(1, movie(3) + "," + movie(4)));

		Map<Long, CandidateCategory> candidates = refresher.fetch();

		assertThat(candidates).containsExactly(Map.entry(1L, CandidateCategory.RECENT),
				Map.entry(2L, CandidateCategory.RECENT), Map.entry(3L, CandidateCategory.FRENCH),
				Map.entry(4L, CandidateCategory.CLASSIC));
	}

	@Test
	void recentMoviesAreTheatricalReleasesInFranceOverTheLast90DaysOfParis() {
		when(tmdbClient.discoverMovies(any(), anyInt())).thenReturn(page(0, ""));

		refresher.fetch();

		verify(tmdbClient).discoverMovies(argThat(filters -> filters.get("with_release_type") != null
				&& filters.get("region").equals("FR") && filters.get("release_date.lte").equals("2026-12-15")
				&& filters.get("release_date.gte").equals("2026-09-16")
				&& filters.get("sort_by").equals("popularity.desc") && filters.get("vote_count.gte").equals("50")
				&& filters.get("without_genres").equals("99") && filters.get("include_adult").equals("false")),
				eq(1));
	}

	@Test
	void recentListStopsAtItsLimitAcrossPages() {
		when(tmdbClient.discoverMovies(any(), anyInt())).thenReturn(page(0, ""));
		discover("with_release_type", "3", 1, page(5, movie(1) + "," + movie(2)));
		discover("with_release_type", "3", 2, page(5, movie(3) + "," + movie(4)));

		Map<Long, CandidateCategory> candidates = refresher.fetch();

		assertThat(candidates).containsOnlyKeys(1L, 2L, 3L);
		verify(tmdbClient, never()).discoverMovies(argThat(filters -> filters.containsKey("with_release_type")), eq(3));
	}

	@Test
	void popularListsStopAtMaxPagesOrTotalPages() {
		when(tmdbClient.discoverMovies(any(), anyInt())).thenReturn(page(0, ""));
		// classiques : max-pages = 3 alors que TMDB en annonce 50
		discover("vote_count.gte", "5000", 1, page(50, movie(10)));
		discover("vote_count.gte", "5000", 2, page(50, movie(11)));
		discover("vote_count.gte", "5000", 3, page(50, movie(12)));
		// français : une seule page chez TMDB
		discover("with_original_language", "fr", 1, page(1, movie(20)));

		Map<Long, CandidateCategory> candidates = refresher.fetch();

		assertThat(candidates).containsOnlyKeys(10L, 11L, 12L, 20L);
		verify(tmdbClient, never()).discoverMovies(argThat(filters -> "5000".equals(filters.get("vote_count.gte"))),
				eq(4));
		verify(tmdbClient, never())
			.discoverMovies(argThat(filters -> "fr".equals(filters.get("with_original_language"))), eq(2));
	}

	@Test
	void adultDocumentaryAndPosterlessResultsAreSkipped() {
		when(tmdbClient.discoverMovies(any(), anyInt())).thenReturn(page(0, ""));
		discover("vote_count.gte", "5000", 1, page(1, """
				{"id":1,"adult":true,"poster_path":"/p.jpg"},
				{"id":2,"poster_path":"/p.jpg","genre_ids":[99,18]},
				{"id":3,"poster_path":null},
				%s""".formatted(movie(4))));

		assertThat(refresher.fetch()).containsOnlyKeys(4L);
	}

	@Test
	void emptyAnswerFromTmdbKeepsTheCurrentList() {
		when(tmdbClient.discoverMovies(any(), anyInt())).thenReturn(page(0, ""));

		assertThat(refresher.refresh()).isEmpty();
		verifyNoInteractions(repository, transaction);
	}
}
