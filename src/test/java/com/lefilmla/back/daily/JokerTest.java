package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.ForbiddenException;
import java.util.List;
import org.junit.jupiter.api.Test;

class JokerTest {

	@Test
	void unlockFollowsTheGridAndTheRequiredJoker() {
		assertThat(Joker.TITLE.isUnlocked(2, List.of())).isFalse();
		assertThat(Joker.TITLE.isUnlocked(3, List.of())).isTrue();
		assertThat(Joker.FACE.isUnlocked(10, List.of())).isFalse();
		assertThat(Joker.FACE.isUnlocked(10, List.of(Joker.FACE_BLURRED))).isTrue();
		assertThat(Joker.POSTER.isUnlocked(9, List.of(Joker.POSTER_BLURRED))).isFalse();
	}

	@Test
	void nextUnlockIsTheNextTier() {
		assertThat(Joker.nextUnlockAt(0)).isEqualTo(3);
		assertThat(Joker.nextUnlockAt(3)).isEqualTo(5);
		assertThat(Joker.nextUnlockAt(7)).isEqualTo(8);
		assertThat(Joker.nextUnlockAt(10)).isNull();
	}

	@Test
	void usedOrLockedJokerIsRefused() {
		assertThatThrownBy(() -> Joker.TITLE.checkUsable(5, List.of(Joker.TITLE))).isInstanceOf(ConflictException.class);
		assertThatThrownBy(() -> Joker.STILL.checkUsable(9, List.of())).isInstanceOf(ForbiddenException.class);
	}

	@Test
	void jokersComeOffTheScoreDownToTheFloor() {
		assertThat(ScoreCalculator.score(true, 3, JokerUse.penalty(List.of(JokerUse.paid(Joker.TITLE),
				new JokerUse(Joker.TAGLINE, 0))))).isEqualTo(750);
		assertThat(ScoreCalculator.score(true, 10, 900)).isEqualTo(100);
		assertThat(ScoreCalculator.score(false, 3, 100)).isZero();
	}
}
