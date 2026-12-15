package com.lefilmla.back.daily;

import com.lefilmla.back.daily.Criterion.Direction;
import com.lefilmla.back.daily.Criterion.Item;
import com.lefilmla.back.daily.Criterion.Key;
import com.lefilmla.back.daily.Criterion.Status;
import com.lefilmla.back.daily.MovieFacts.Named;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Compare un essai au film mystère, critère par critère. Une donnée absente d'un des deux films donne
 * {@code UNKNOWN}, sauf la saga : ne pas en avoir est l'état normal, cela donne {@code WRONG} (un {@code UNKNOWN}
 * révélerait que le film mystère n'appartient à aucune saga).
 */
@Component
public class MovieComparator {

	/** Comment un critère à plusieurs valeurs devient CORRECT ou PARTIAL. */
	private enum ListRule {
		/** Mêmes valeurs : CORRECT ; au moins une en commun : PARTIAL (genres, pays). */
		SAME_OR_OVERLAP,
		/** Au moins une en commun : CORRECT (réalisateurs, compositeur). */
		OVERLAP_CORRECT,
		/** Au moins une en commun : PARTIAL (acteurs, scénaristes, studios). */
		OVERLAP_PARTIAL
	}

	private final ComparisonProperties thresholds;

	public MovieComparator(ComparisonProperties thresholds) {
		this.thresholds = thresholds;
	}

	public int castSize() {
		return thresholds.castSize();
	}

	/** Les 13 critères dans l'ordre d'affichage ; tous CORRECT si l'essai est le film mystère. */
	public List<Criterion> compare(MovieFacts guess, MovieFacts mystery) {
		List<Criterion> criteria = List.of(
				year(guess.year(), mystery.year()),
				list(Key.GENRES, guess.genres(), mystery.genres(), ListRule.SAME_OR_OVERLAP, false),
				list(Key.DIRECTORS, guess.directors(), mystery.directors(), ListRule.OVERLAP_CORRECT, false),
				list(Key.CAST, guess.cast(), mystery.cast(), ListRule.OVERLAP_PARTIAL, true),
				list(Key.COUNTRIES, guess.countries(), mystery.countries(), ListRule.SAME_OR_OVERLAP, false),
				language(guess.language(), mystery.language()),
				runtime(guess.runtime(), mystery.runtime()),
				rating(guess.rating(), mystery.rating()),
				revenue(guess.revenue(), mystery.revenue()),
				list(Key.COMPOSER, guess.composers(), mystery.composers(), ListRule.OVERLAP_CORRECT, false),
				list(Key.WRITERS, guess.writers(), mystery.writers(), ListRule.OVERLAP_PARTIAL, true),
				list(Key.STUDIOS, guess.studios(), mystery.studios(), ListRule.OVERLAP_PARTIAL, true),
				collection(guess.collection(), mystery.collection()));
		if (guess.id() != mystery.id()) {
			return criteria;
		}
		return criteria.stream()
			.map(c -> new Criterion(c.key(), Status.CORRECT, null, c.value(),
					c.items().stream().map(item -> new Item(item.label(), true, item.image())).toList()))
			.toList();
	}

	private Criterion year(Integer guess, Integer mystery) {
		String value = guess == null ? null : guess.toString();
		if (guess == null || mystery == null) {
			return unknown(Key.YEAR, value);
		}
		return numeric(Key.YEAR, mystery - guess, 0, thresholds.yearPartial(), value);
	}

	private Criterion runtime(Integer guess, Integer mystery) {
		String value = guess == null ? null : guess.toString();
		if (guess == null || mystery == null) {
			return unknown(Key.RUNTIME, value);
		}
		return numeric(Key.RUNTIME, mystery - guess, thresholds.runtimeCorrect(), thresholds.runtimePartial(), value);
	}

	/** Notes comparées en dixièmes entiers : pas d'erreur d'arrondi sur les seuils (7,0 contre 7,3). */
	private Criterion rating(Double guess, Double mystery) {
		String value = guess == null ? null : String.format(Locale.ROOT, "%.1f", guess);
		if (guess == null || mystery == null) {
			return unknown(Key.RATING, value);
		}
		return numeric(Key.RATING, tenths(mystery) - tenths(guess), tenths(thresholds.ratingCorrect()),
				tenths(thresholds.ratingPartial()), value);
	}

	private Criterion revenue(Long guess, Long mystery) {
		String value = guess == null ? null : guess.toString();
		if (guess == null || mystery == null) {
			return unknown(Key.REVENUE, value);
		}
		double gap = Math.abs((double) mystery - guess) / mystery;
		Status status = gap <= thresholds.revenueCorrect() ? Status.CORRECT
				: gap <= thresholds.revenuePartial() ? Status.PARTIAL : Status.WRONG;
		return new Criterion(Key.REVENUE, status, direction(Long.compare(mystery, guess)), value, List.of());
	}

	private Criterion numeric(Key key, long difference, long correct, long partial, String value) {
		long gap = Math.abs(difference);
		Status status = gap <= correct ? Status.CORRECT : gap <= partial ? Status.PARTIAL : Status.WRONG;
		return new Criterion(key, status, direction(Long.signum(difference)), value, List.of());
	}

	private Criterion language(String guess, String mystery) {
		if (guess == null || mystery == null) {
			return unknown(Key.LANGUAGE, guess);
		}
		return new Criterion(Key.LANGUAGE, guess.equals(mystery) ? Status.CORRECT : Status.WRONG, null, guess,
				List.of());
	}

	private Criterion collection(Named guess, Named mystery) {
		if (guess == null) {
			return new Criterion(Key.COLLECTION, Status.WRONG, null, null, List.of());
		}
		boolean same = mystery != null && guess.key().equals(mystery.key());
		return new Criterion(Key.COLLECTION, same ? Status.CORRECT : Status.WRONG, null, guess.label(), List.of());
	}

	private Criterion list(Key key, List<Named> guess, List<Named> mystery, ListRule rule, boolean commonOnly) {
		if (guess.isEmpty() || mystery.isEmpty()) {
			return unknown(key, null);
		}
		Set<String> mysteryKeys = mystery.stream().map(Named::key).collect(Collectors.toSet());
		Set<String> guessKeys = guess.stream().map(Named::key).collect(Collectors.toSet());
		List<Item> items = new ArrayList<>();
		for (Named named : guess) {
			boolean common = mysteryKeys.contains(named.key());
			if (common || !commonOnly) {
				items.add(new Item(named.label(), common, named.image()));
			}
		}
		boolean overlap = guessKeys.stream().anyMatch(mysteryKeys::contains);
		Status status = switch (rule) {
			case SAME_OR_OVERLAP -> guessKeys.equals(mysteryKeys) ? Status.CORRECT
					: overlap ? Status.PARTIAL : Status.WRONG;
			case OVERLAP_CORRECT -> overlap ? Status.CORRECT : Status.WRONG;
			case OVERLAP_PARTIAL -> overlap ? Status.PARTIAL : Status.WRONG;
		};
		return new Criterion(key, status, null, null, items);
	}

	private static Criterion unknown(Key key, String value) {
		return new Criterion(key, Status.UNKNOWN, null, value, List.of());
	}

	private static Direction direction(int sign) {
		return sign > 0 ? Direction.HIGHER : sign < 0 ? Direction.LOWER : null;
	}

	private static long tenths(double value) {
		return Math.round(value * 10);
	}
}
