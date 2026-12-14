package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.client.TmdbClient;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

/** Tirage du film du jour sur une vraie base : unicité par date sous concurrence, exclusions, candidats écartés. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DailyMovieDrawIntegrationTest {

	@Autowired
	DailyMovieService service;

	@Autowired
	DailyMovieRepository movies;

	@Autowired
	DailyCandidateRepository candidates;

	@MockitoBean
	TmdbClient tmdbClient;

	@BeforeEach
	void setUp() {
		movies.deleteAll();
		candidates.deleteAll();
		when(tmdbClient.movieWithCredits(anyLong()))
			.thenAnswer(invocation -> DailyTestData.eligibleMovie(invocation.getArgument(0)));
	}

	private void addCandidates(CandidateCategory category, long... ids) {
		for (long id : ids) {
			candidates.save(new DailyCandidate(id, category, Instant.now()));
		}
	}

	@Test
	void concurrentDrawsForTheSameDateAllGetTheSameMovie() throws Exception {
		addCandidates(CandidateCategory.CLASSIC, LongStream.rangeClosed(1, 50).toArray());
		addCandidates(CandidateCategory.FRENCH, LongStream.rangeClosed(51, 100).toArray());
		LocalDate date = LocalDate.of(2027, 3, 1);
		int threads = 8;
		CyclicBarrier start = new CyclicBarrier(threads);
		List<Callable<Long>> draws = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			draws.add(() -> {
				start.await();
				return service.movieFor(date).getTmdbId();
			});
		}

		Set<Long> drawn = new HashSet<>();
		try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
			for (Future<Long> result : executor.invokeAll(draws)) {
				drawn.add(result.get());
			}
		}

		assertThat(drawn).hasSize(1);
		assertThat(movies.findById(date)).get()
			.satisfies(movie -> {
				assertThat(movie.getTmdbId()).isEqualTo(drawn.iterator().next());
				assertThat(movie.getSource()).isEqualTo(DailyMovieSource.AUTO);
			});
		assertThat(movies.count()).isEqualTo(1);
	}

	@Test
	void sameDateGivesTheSameMovieWithoutDrawingAgain() {
		addCandidates(CandidateCategory.CLASSIC, 1, 2, 3, 4, 5);
		LocalDate date = LocalDate.of(2027, 3, 1);

		long first = service.movieFor(date).getTmdbId();

		for (int i = 0; i < 10; i++) {
			assertThat(service.movieFor(date).getTmdbId()).isEqualTo(first);
		}
	}

	@Test
	void movieAlreadyPlayedWithinAYearOrScheduledIsNotDrawnAgain() {
		addCandidates(CandidateCategory.CLASSIC, 1, 2, 3);
		LocalDate date = LocalDate.of(2027, 3, 1);
		movies.insertIfAbsent(date.minusDays(364), 1, "AUTO", Instant.now(), null);
		movies.insertIfAbsent(date.plusDays(3), 2, "ADMIN", Instant.now(), null);

		assertThat(service.movieFor(date).getTmdbId()).isEqualTo(3);
	}

	@Test
	void movieLastPlayedMoreThanAYearAgoCanComeBack() {
		addCandidates(CandidateCategory.CLASSIC, 1);
		LocalDate date = LocalDate.of(2027, 3, 1);
		movies.insertIfAbsent(date.minusDays(365), 1, "AUTO", Instant.now(), null);

		assertThat(service.movieFor(date).getTmdbId()).isEqualTo(1);
	}

	@Test
	void consecutiveDaysNeverRepeatAMovie() {
		addCandidates(CandidateCategory.CLASSIC, LongStream.rangeClosed(1, 10).toArray());
		LocalDate start = LocalDate.of(2027, 3, 1);

		Set<Long> drawn = new HashSet<>();
		for (int day = 0; day < 10; day++) {
			drawn.add(service.movieFor(start.plusDays(day)).getTmdbId());
		}

		assertThat(drawn).hasSize(10);
		assertThatThrownBy(() -> service.movieFor(start.plusDays(10)))
			.isInstanceOf(DailyMovieUnavailableException.class);
	}

	@Test
	void ineligibleCandidateIsNeverDrawn() {
		addCandidates(CandidateCategory.CLASSIC, 1, 2);
		when(tmdbClient.movieWithCredits(1L)).thenReturn(castlessMovie());

		assertThat(service.movieFor(LocalDate.of(2027, 3, 1)).getTmdbId()).isEqualTo(2);
	}

	@Test
	void ineligibleCandidateIsRemovedFromTheList() {
		addCandidates(CandidateCategory.CLASSIC, 1);
		when(tmdbClient.movieWithCredits(1L)).thenReturn(castlessMovie());

		assertThatThrownBy(() -> service.movieFor(LocalDate.of(2027, 3, 1)))
			.isInstanceOf(DailyMovieUnavailableException.class);
		assertThat(candidates.existsById(1L)).isFalse();
	}

	private static JsonNode castlessMovie() {
		return DailyTestData.JSON.readTree("{\"id\":1,\"poster_path\":\"/p.jpg\",\"credits\":{\"cast\":[]}}");
	}

	@Test
	void noCandidateMeansUnavailable() {
		assertThatThrownBy(() -> service.movieFor(LocalDate.of(2027, 3, 1)))
			.isInstanceOf(DailyMovieUnavailableException.class);
	}
}
