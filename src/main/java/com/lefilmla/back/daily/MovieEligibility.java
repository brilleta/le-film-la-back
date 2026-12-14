package com.lefilmla.back.daily;

import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * Un film peut être film du jour s'il n'est ni pour adultes ni d'un genre écarté (documentaire), et s'il a une
 * affiche, un casting et au moins un réalisateur : sinon plusieurs critères et indices du jeu seraient vides.
 */
public final class MovieEligibility {

	private MovieEligibility() {
	}

	/** {@code movie} : détails TMDB avec {@code credits}. */
	public static boolean isEligible(JsonNode movie, Set<Integer> excludedGenres) {
		if (movie.path("adult").asBoolean(false) || movie.path("poster_path").asString("").isBlank()
				|| movie.path("credits").path("cast").isEmpty()) {
			return false;
		}
		for (JsonNode genre : movie.path("genres")) {
			if (excludedGenres.contains(genre.path("id").asInt())) {
				return false;
			}
		}
		for (JsonNode member : movie.path("credits").path("crew")) {
			if ("Director".equals(member.path("job").asString(""))) {
				return true;
			}
		}
		return false;
	}
}
