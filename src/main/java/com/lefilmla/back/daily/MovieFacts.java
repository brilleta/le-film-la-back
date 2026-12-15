package com.lefilmla.back.daily;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Ce que le jeu compare d'un film, extrait des détails TMDB (avec {@code credits}). Une donnée absente vaut null
 * (ou une liste vide) : durée, box-office et note à 0 chez TMDB signifient « inconnu ».
 */
public record MovieFacts(long id, String title, Integer year, String posterPath, List<Named> genres,
		List<Named> directors, List<Named> cast, List<Named> countries, String language, Integer runtime,
		Double rating, Long revenue, List<Named> composers, List<Named> writers, List<Named> studios,
		Named collection) {

	/**
	 * Élément comparé par identité ({@code key} : id TMDB ou code ISO) et affiché par son libellé. {@code image} :
	 * chemin TMDB de la photo d'une personne (acteur, équipe), null sinon ou si TMDB n'en a pas.
	 */
	public record Named(String key, String label, String image) {

		public Named(String key, String label) {
			this(key, label, null);
		}
	}

	public static MovieFacts from(JsonNode movie, int castSize) {
		JsonNode credits = movie.path("credits");
		JsonNode collection = movie.path("belongs_to_collection");
		return new MovieFacts(movie.path("id").asLong(), movie.path("title").asString(""),
				year(movie.path("release_date").asString("")), text(movie.path("poster_path")),
				named(movie.path("genres"), "id", "name", Integer.MAX_VALUE),
				crew(credits, "job", "Director"),
				people(credits.path("cast"), castSize),
				named(movie.path("production_countries"), "iso_3166_1", "iso_3166_1", Integer.MAX_VALUE),
				text(movie.path("original_language")),
				positiveInt(movie.path("runtime")),
				movie.path("vote_count").asInt(0) > 0 ? movie.path("vote_average").asDouble() : null,
				movie.path("revenue").asLong(0) > 0 ? movie.path("revenue").asLong() : null,
				crew(credits, "job", "Original Music Composer"),
				crew(credits, "department", "Writing"),
				named(movie.path("production_companies"), "id", "name", Integer.MAX_VALUE),
				collection.path("id").asLong(0) > 0
						? new Named(collection.path("id").asString(), collection.path("name").asString("")) : null);
	}

	private static Integer year(String releaseDate) {
		if (releaseDate.length() < 4) {
			return null;
		}
		try {
			return Integer.valueOf(releaseDate.substring(0, 4));
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	private static String text(JsonNode node) {
		String value = node.asString("");
		return value == null || value.isBlank() ? null : value;
	}

	private static Integer positiveInt(JsonNode node) {
		int value = node.asInt(0);
		return value > 0 ? value : null;
	}

	/** Éléments distincts par clé, dans l'ordre TMDB (générique pour le casting). */
	private static List<Named> named(JsonNode array, String keyField, String labelField, int limit) {
		Map<String, Named> items = new LinkedHashMap<>();
		for (JsonNode item : array) {
			if (items.size() >= limit) {
				break;
			}
			String key = item.path(keyField).asString("");
			if (!key.isBlank()) {
				items.putIfAbsent(key, new Named(key, item.path(labelField).asString("")));
			}
		}
		return new ArrayList<>(items.values());
	}

	/** Acteurs distincts dans l'ordre du générique, avec leur photo. */
	private static List<Named> people(JsonNode cast, int limit) {
		Map<String, Named> people = new LinkedHashMap<>();
		for (JsonNode person : cast) {
			if (people.size() >= limit) {
				break;
			}
			String key = person.path("id").asString("");
			if (!key.isBlank()) {
				people.putIfAbsent(key, person(key, person));
			}
		}
		return new ArrayList<>(people.values());
	}

	private static Named person(String key, JsonNode person) {
		return new Named(key, person.path("name").asString(""), text(person.path("profile_path")));
	}

	/** Membres de l'équipe dont {@code field} vaut {@code value}, distincts (un scénariste peut avoir deux postes). */
	private static List<Named> crew(JsonNode credits, String field, String value) {
		Map<String, Named> members = new LinkedHashMap<>();
		for (JsonNode member : credits.path("crew")) {
			String key = member.path("id").asString("");
			if (value.equals(member.path(field).asString("")) && !key.isBlank()) {
				members.putIfAbsent(key, person(key, member));
			}
		}
		return new ArrayList<>(members.values());
	}
}
