package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PlayerStatsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

	private static DailyGame won(int daysAgo, int attempts) {
		return new DailyGame(TODAY.minusDays(daysAgo), GameStatus.WON, attempts);
	}

	private static DailyGame lost(int daysAgo) {
		return new DailyGame(TODAY.minusDays(daysAgo), GameStatus.GAVE_UP, 4);
	}

	@Test
	void noGameGivesZeroes() {
		PlayerStats stats = PlayerStatsService.compute(List.of(), TODAY);

		assertThat(stats.played()).isZero();
		assertThat(stats.winRate()).isZero();
		assertThat(stats.currentStreak()).isZero();
		assertThat(stats.bestStreak()).isZero();
		assertThat(stats.distribution()).isEmpty();
	}

	@Test
	void countsGamesWinsAndGuessDistribution() {
		PlayerStats stats = PlayerStatsService.compute(List.of(won(4, 3), lost(3), won(2, 3), won(1, 7)), TODAY);

		assertThat(stats.played()).isEqualTo(4);
		assertThat(stats.won()).isEqualTo(3);
		assertThat(stats.winRate()).isEqualTo(0.75);
		assertThat(stats.distribution()).containsExactly(Map.entry(3, 2), Map.entry(7, 1));
	}

	@Test
	void currentStreakKeepsYesterdaysRunWhileTodayIsNotPlayed() {
		PlayerStats stats = PlayerStatsService.compute(List.of(won(3, 2), won(2, 2), won(1, 2)), TODAY);

		assertThat(stats.currentStreak()).isEqualTo(3);
		assertThat(stats.bestStreak()).isEqualTo(3);
	}

	@Test
	void currentStreakIncludesTodayOnceWon() {
		assertThat(PlayerStatsService.compute(List.of(won(1, 2), won(0, 5)), TODAY).currentStreak()).isEqualTo(2);
	}

	@Test
	void givingUpOrSkippingADayBreaksTheStreak() {
		assertThat(PlayerStatsService.compute(List.of(won(2, 2), won(1, 2), lost(0)), TODAY).currentStreak()).isZero();
		PlayerStats skipped = PlayerStatsService.compute(List.of(won(5, 2), won(4, 2), won(3, 2), won(1, 2)), TODAY);
		assertThat(skipped.currentStreak()).isEqualTo(1);
		assertThat(skipped.bestStreak()).isEqualTo(3);
	}

	@Test
	void oldStreakIsTheBestButNotTheCurrentOne() {
		PlayerStats stats = PlayerStatsService.compute(List.of(won(10, 1), won(9, 1), won(8, 1), lost(7), won(1, 1)),
				TODAY);

		assertThat(stats.bestStreak()).isEqualTo(3);
		assertThat(stats.currentStreak()).isEqualTo(1);
	}
}
