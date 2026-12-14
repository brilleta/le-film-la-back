package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CategoryPickTest {

	private static final Map<CandidateCategory, Integer> WEIGHTS = DailyTestData.properties().weights();

	private static Map<CandidateCategory, List<Long>> pools(List<Long> classic, List<Long> french, List<Long> recent) {
		Map<CandidateCategory, List<Long>> pools = new EnumMap<>(CandidateCategory.class);
		pools.put(CandidateCategory.CLASSIC, classic);
		pools.put(CandidateCategory.FRENCH, french);
		pools.put(CandidateCategory.RECENT, recent);
		return pools;
	}

	@Test
	void categoriesFollowTheConfiguredWeights() {
		Map<CandidateCategory, List<Long>> pools = pools(List.of(1L), List.of(2L), List.of(3L));
		Random random = new Random(42);
		Map<CandidateCategory, Integer> counts = new EnumMap<>(CandidateCategory.class);
		for (int i = 0; i < 10_000; i++) {
			counts.merge(DailyMovieService.pickCategory(WEIGHTS, pools, random), 1, Integer::sum);
		}
		assertThat(counts.get(CandidateCategory.CLASSIC)).isBetween(5700, 6300);
		assertThat(counts.get(CandidateCategory.FRENCH)).isBetween(2200, 2800);
		assertThat(counts.get(CandidateCategory.RECENT)).isBetween(1200, 1800);
	}

	@Test
	void emptyCategoryIsSkipped() {
		Map<CandidateCategory, List<Long>> pools = pools(List.of(), List.of(2L), List.of());
		Random random = new Random(1);
		for (int i = 0; i < 100; i++) {
			assertThat(DailyMovieService.pickCategory(WEIGHTS, pools, random)).isEqualTo(CandidateCategory.FRENCH);
		}
	}

	@Test
	void categoryWithoutWeightIsNeverPicked() {
		Map<CandidateCategory, Integer> weights = Map.of(CandidateCategory.CLASSIC, 1);
		Map<CandidateCategory, List<Long>> pools = pools(List.of(1L), List.of(2L), List.of(3L));
		Random random = new Random(1);
		for (int i = 0; i < 100; i++) {
			assertThat(DailyMovieService.pickCategory(weights, pools, random)).isEqualTo(CandidateCategory.CLASSIC);
		}
	}

	@Test
	void noCandidateLeftGivesNull() {
		assertThat(DailyMovieService.pickCategory(WEIGHTS, pools(List.of(), List.of(), List.of()), new Random()))
			.isNull();
	}
}
