package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HintPropertiesTest {

	static final HintProperties HINTS = new HintProperties(5, 8, 12, List.of(6, 16), "https://img.test/w92");

	@ParameterizedTest
	@CsvSource({ "0, 0, 5", "4, 0, 5", "5, 0, 8", "7, 0, 8", "8, 1, 12", "11, 1, 12", "12, 2, ", "40, 2, " })
	void hintsUnlockAt5_8And12Guesses(int attempts, int posterLevel, Integer nextHintAt) {
		assertThat(HINTS.posterLevel(attempts)).isEqualTo(posterLevel);
		assertThat(HINTS.nextHintAt(attempts)).isEqualTo(nextHintAt);
	}
}
