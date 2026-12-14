package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ScoreCalculatorTest {

	@ParameterizedTest
	@CsvSource({ "1, 1000", "2, 925", "5, 700", "12, 175", "13, 100", "14, 100", "100, 100" })
	void scoreDecreasesBy75PerGuessDownTo100(int guesses, int expected) {
		assertThat(ScoreCalculator.score(true, guesses)).isEqualTo(expected);
	}

	@Test
	void givingUpScoresZero() {
		assertThat(ScoreCalculator.score(false, 0)).isZero();
		assertThat(ScoreCalculator.score(false, 7)).isZero();
	}

	@Test
	void winningWithoutAGuessIsImpossible() {
		assertThatThrownBy(() -> ScoreCalculator.score(true, 0)).isInstanceOf(IllegalArgumentException.class);
	}
}
