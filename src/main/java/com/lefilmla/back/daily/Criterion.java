package com.lefilmla.back.daily;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Résultat d'un critère pour un essai. {@code value} et {@code items} décrivent toujours le film proposé, jamais le
 * film mystère : pour les critères numériques, seule la flèche ({@code direction}) parle de lui.
 *
 * @param direction le film mystère est plus récent / plus long / mieux noté / plus rentable ({@code HIGHER}) ou
 * l'inverse ; null si égal ou inconnu
 * @param items valeurs du film proposé, avec {@code common} pour celles du film mystère ; pour les acteurs,
 * scénaristes et studios, seulement celles en commun
 */
public record Criterion(Key key, Status status, Direction direction, String value, List<Item> items) {

	public enum Key {
		YEAR, GENRES, DIRECTORS, CAST, COUNTRIES, LANGUAGE, RUNTIME, RATING, REVENUE, COMPOSER, WRITERS, STUDIOS,
		COLLECTION
	}

	public enum Status {
		CORRECT, PARTIAL, WRONG, UNKNOWN
	}

	public enum Direction {
		HIGHER, LOWER
	}

	/**
	 * {@code image} : chemin TMDB de la photo (acteurs et équipe), absent du JSON sinon. Les parties enregistrées
	 * avant son ajout n'en ont pas.
	 */
	public record Item(String label, boolean common, @JsonInclude(JsonInclude.Include.NON_NULL) String image) {

		public Item(String label, boolean common) {
			this(label, common, null);
		}
	}
}
