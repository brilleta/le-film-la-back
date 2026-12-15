package com.lefilmla.back.daily;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Texte de l'indice « slogan » : le slogan TMDB, sinon le premier tiers du synopsis. Titre, noms des acteurs, de
 * leurs personnages et des réalisateurs sont masqués, y compris dans le slogan (« Neo est l'élu »).
 */
public final class TaglineHint {

	static final String MASK = "███";

	/** Mots isolés plus courts que ça non masqués (« Le », « of ») : seuls les noms entiers le sont. */
	private static final int MIN_WORD_LENGTH = 3;

	private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}'’-]*");

	private TaglineHint() {
	}

	/** {@code movie} : détails TMDB avec {@code credits} ; null si le film n'a ni slogan ni synopsis. */
	public static String of(JsonNode movie, int castSize) {
		String tagline = movie.path("tagline").asString("").trim();
		String text = tagline.isEmpty() ? firstThird(movie.path("overview").asString("").trim()) : tagline;
		return text.isEmpty() ? null : mask(text, forbiddenTerms(movie, castSize));
	}

	/** Premier tiers du synopsis, coupé à la fin d'un mot, suivi de « … ». */
	static String firstThird(String overview) {
		if (overview.isEmpty()) {
			return "";
		}
		int end = Math.max(1, overview.length() / 3);
		while (end < overview.length() && !Character.isWhitespace(overview.charAt(end))) {
			end++;
		}
		String start = overview.substring(0, end).replaceAll("[\\s,;:.]+$", "");
		return end >= overview.length() ? start : start + "…";
	}

	static String mask(String text, Set<String> terms) {
		String masked = text;
		List<String> longestFirst = terms.stream()
			.filter(term -> !term.isBlank())
			.sorted(Comparator.comparingInt(String::length).reversed())
			.toList();
		for (String term : longestFirst) {
			Pattern pattern = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(term) + "(?![\\p{L}\\p{N}])",
					Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
			masked = pattern.matcher(masked).replaceAll(Matcher.quoteReplacement(MASK));
		}
		return masked;
	}

	/** Titres et noms entiers, plus chacun de leurs mots d'au moins 3 lettres (« Amélie », « Poulain »). */
	static Set<String> forbiddenTerms(JsonNode movie, int castSize) {
		Set<String> names = new LinkedHashSet<>();
		names.add(movie.path("title").asString(""));
		names.add(movie.path("original_title").asString(""));
		int count = 0;
		for (JsonNode actor : movie.path("credits").path("cast")) {
			if (count++ >= castSize) {
				break;
			}
			names.add(actor.path("name").asString(""));
			// « Thomas A. Anderson / Neo » : un personnage peut avoir plusieurs noms
			for (String character : actor.path("character").asString("").split("/")) {
				names.add(character.trim());
			}
		}
		for (JsonNode member : movie.path("credits").path("crew")) {
			if ("Director".equals(member.path("job").asString(""))) {
				names.add(member.path("name").asString(""));
			}
		}
		return terms(names);
	}

	/** Titre et titre original, entiers et mot par mot (pour masquer le titre dans les noms de personnages). */
	static Set<String> titleTerms(JsonNode movie) {
		return terms(List.of(movie.path("title").asString(""), movie.path("original_title").asString("")));
	}

	private static Set<String> terms(Collection<String> names) {
		Set<String> terms = new LinkedHashSet<>();
		for (String name : names) {
			if (name.isBlank()) {
				continue;
			}
			terms.add(name.trim());
			Matcher words = WORD.matcher(name);
			while (words.find()) {
				if (words.group().length() >= MIN_WORD_LENGTH) {
					terms.add(words.group());
				}
			}
		}
		return terms;
	}
}
