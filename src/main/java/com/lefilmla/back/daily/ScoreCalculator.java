package com.lefilmla.back.daily;

/**
 * Score d'une partie : 1 000 points trouvé du premier coup, 75 de moins par essai suivant et le coût des jokers pris,
 * 100 au minimum ; 0 si abandon.
 */
public final class ScoreCalculator {

	static final int MAX_SCORE = 1000;

	static final int PENALTY_PER_GUESS = 75;

	static final int MIN_SCORE = 100;

	private ScoreCalculator() {
	}

	/** {@code guesses} : nombre d'essais, celui qui a trouvé compris. */
	public static int score(boolean found, int guesses) {
		return score(found, guesses, 0);
	}

	/** {@code jokerPenalty} : points retirés par les jokers pris (voir {@link JokerUse#penalty}). */
	public static int score(boolean found, int guesses, int jokerPenalty) {
		if (!found) {
			return 0;
		}
		if (guesses < 1) {
			throw new IllegalArgumentException("Au moins un essai pour trouver : " + guesses);
		}
		return Math.max(MIN_SCORE, MAX_SCORE - PENALTY_PER_GUESS * (guesses - 1) - jokerPenalty);
	}
}
