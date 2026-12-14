package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.events.daily.DailyGameFinishedEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Comptage des fins de partie : idempotent, sûr en concurrence, moyenne et répartition des gagnants. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DailyGlobalStatsIntegrationTest {

	@Autowired
	DailyGlobalStatsService service;

	/** Une date propre à chaque test (parmi 300 000 jours) : les autres tests ne publient que pour aujourd'hui. */
	private static LocalDate freshDate() {
		return LocalDate.of(1000, 1, 1).plusDays(ThreadLocalRandom.current().nextLong(300_000));
	}

	private static DailyGameFinishedEvent event(LocalDate date, boolean found, int attempts) {
		return new DailyGameFinishedEvent(1, UUID.randomUUID(), date, found, attempts,
				ScoreCalculator.score(found, attempts), false, Instant.now());
	}

	@Test
	void dayWithoutGameHasZeroes() {
		DailyGlobalStats stats = service.stats(LocalDate.of(1999, 1, 1));

		assertThat(stats.played()).isZero();
		assertThat(stats.averageGuesses()).isNull();
		assertThat(stats.distribution()).isEmpty();
	}

	@Test
	void countsWinsLossesAverageAndDistribution() {
		LocalDate date = freshDate();
		service.record(event(date, true, 3));
		service.record(event(date, true, 3));
		service.record(event(date, true, 6));
		service.record(event(date, false, 9));

		DailyGlobalStats stats = service.stats(date);

		assertThat(stats.played()).isEqualTo(4);
		assertThat(stats.won()).isEqualTo(3);
		assertThat(stats.winRate()).isEqualTo(0.75);
		assertThat(stats.averageGuesses()).isEqualTo(4.0);
		assertThat(stats.distribution()).containsExactly(Map.entry(3, 2), Map.entry(6, 1));
		assertThat(service.stats(date, date)).containsOnlyKeys(date);
	}

	@Test
	void redeliveredEventIsCountedOnce() {
		LocalDate date = freshDate();
		DailyGameFinishedEvent event = event(date, true, 2);

		assertThat(service.record(event)).isTrue();
		assertThat(service.record(event)).isFalse();

		assertThat(service.stats(date).played()).isEqualTo(1);
		assertThat(service.stats(date).distribution()).containsExactly(Map.entry(2, 1));
	}

	@Test
	void concurrentEventsOfTheSameDayAreAllCounted() throws Exception {
		LocalDate date = freshDate();
		int threads = 8;
		CyclicBarrier start = new CyclicBarrier(threads);
		List<Callable<Boolean>> calls = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			calls.add(() -> {
				start.await();
				return service.record(event(date, true, 5));
			});
		}
		try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
			for (Future<Boolean> result : executor.invokeAll(calls)) {
				assertThat(result.get()).isTrue();
			}
		}

		assertThat(service.stats(date).won()).isEqualTo(threads);
		assertThat(service.stats(date).distribution()).containsExactly(Map.entry(5, threads));
	}
}
