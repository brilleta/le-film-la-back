package com.lefilmla.back.daily;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.daily.Hints.JokerState;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.InvalidRequestException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Contenu des jokers, tiré du film du jour : textes masqués (aucun nom d'acteur, de réalisateur ni mot du titre) et
 * images réduites ou recadrées. Le film du jour vient du cache TMDB : le calculer à chaque essai ne coûte rien.
 */
@Component
public class JokerHints {

	static final int MAX_KEYWORDS = 8;

	static final int MAX_CHARACTERS = 5;

	/** Largeur servie des images floues (quelques pixels, agrandis et adoucis par le front) et du visage net. */
	static final int POSTER_BLURRED_WIDTH = 6;

	static final int POSTER_WIDTH = 16;

	static final int FACE_BLURRED_WIDTH = 10;

	static final int FACE_WIDTH = 120;

	private static final Set<String> SELF_ROLES = Set.of("himself", "herself", "self", "themselves", "lui-même",
			"elle-même");

	private final DailyMovieService dailyMovies;

	private final TmdbClient tmdbClient;

	private final MovieComparator comparator;

	private final HintImages images;

	private final HintProperties properties;

	public JokerHints(DailyMovieService dailyMovies, TmdbClient tmdbClient, MovieComparator comparator,
			HintImages images, HintProperties properties) {
		this.dailyMovies = dailyMovies;
		this.tmdbClient = tmdbClient;
		this.comparator = comparator;
		this.images = images;
		this.properties = properties;
	}

	/** Jokers et indices révélés après {@code attempts} essais, {@code uses} étant les jokers déjà pris. */
	public Hints hints(LocalDate date, int attempts, Collection<JokerUse> uses) {
		JsonNode movie = mystery(date);
		Set<Joker> used = used(uses);
		List<JokerState> states = new ArrayList<>();
		for (Joker joker : Joker.values()) {
			states.add(new JokerState(joker, joker.cost(), joker.unlockAt(), joker.requires(), joker.isImage(),
					joker.isUnlocked(attempts, used), used.contains(joker), available(joker, movie)));
		}
		return new Hints(states, JokerUse.penalty(uses), Joker.nextUnlockAt(attempts),
				used.contains(Joker.TITLE) ? maskedTitle(movie) : null,
				used.contains(Joker.KEYWORDS) ? keywords(movie) : null,
				used.contains(Joker.TAGLINE) ? TaglineHint.of(movie, comparator.castSize()) : null,
				used.contains(Joker.CHARACTERS) ? characters(movie) : null);
	}

	/**
	 * Vérifie qu'un joker peut être pris : 409 {@code JOKER_USED}, 403 {@code HINT_LOCKED}, 409
	 * {@code JOKER_UNAVAILABLE} si le film du jour n'a pas la donnée (pas d'image, pas de mots-clés…).
	 */
	public void checkUsable(LocalDate date, Joker joker, int attempts, Collection<Joker> used) {
		joker.checkUsable(attempts, used);
		if (!available(joker, mystery(date))) {
			throw new ConflictException("JOKER_UNAVAILABLE", "Cet indice n'existe pas pour le film du jour");
		}
	}

	/** Image d'un joker image (PNG) ; 400 pour un joker texte. Le droit de la voir est vérifié par l'appelant. */
	public byte[] image(LocalDate date, Joker joker) {
		JsonNode movie = mystery(date);
		if (!joker.isImage()) {
			throw new InvalidRequestException("Ce joker n'est pas une image");
		}
		if (!available(joker, movie)) {
			throw new ConflictException("JOKER_UNAVAILABLE", "Cet indice n'existe pas pour le film du jour");
		}
		String poster = properties.imageBase() + "w92" + text(movie.path("poster_path"));
		String face = properties.imageBase() + "w185" + leadProfile(movie);
		return switch (joker) {
			case POSTER_BLURRED -> images.shrunk(poster, POSTER_BLURRED_WIDTH);
			case POSTER -> images.shrunk(poster, POSTER_WIDTH);
			case FACE_BLURRED -> images.shrunk(face, FACE_BLURRED_WIDTH);
			case FACE -> images.shrunk(face, FACE_WIDTH);
			case STILL -> images.cropped(properties.imageBase() + "w780" + text(movie.path("backdrop_path")));
			default -> throw new InvalidRequestException("Ce joker n'est pas une image");
		};
	}

	static Set<Joker> used(Collection<JokerUse> uses) {
		Set<Joker> used = EnumSet.noneOf(Joker.class);
		uses.forEach(use -> used.add(use.joker()));
		return used;
	}

	private boolean available(Joker joker, JsonNode movie) {
		return switch (joker) {
			case TITLE -> !movie.path("title").asString("").isBlank();
			case KEYWORDS -> !keywords(movie).isEmpty();
			case TAGLINE -> TaglineHint.of(movie, comparator.castSize()) != null;
			case CHARACTERS -> !characters(movie).isEmpty();
			case FACE_BLURRED, FACE -> leadProfile(movie) != null;
			case POSTER_BLURRED, POSTER -> text(movie.path("poster_path")) != null;
			case STILL -> text(movie.path("backdrop_path")) != null;
		};
	}

	/** Lettres et chiffres remplacés par {@code _} : on voit le nombre de mots et leur longueur. */
	static String maskedTitle(JsonNode movie) {
		return movie.path("title").asString("").replaceAll("[\\p{L}\\p{N}]", "_");
	}

	/** Mots-clés TMDB, dont tout nom (titre, acteurs, personnages, réalisateurs) est masqué. */
	private List<String> keywords(JsonNode movie) {
		Set<String> forbidden = TaglineHint.forbiddenTerms(movie, comparator.castSize());
		Set<String> keywords = new LinkedHashSet<>();
		for (JsonNode keyword : movie.path("keywords").path("keywords")) {
			String name = keyword.path("name").asString("").trim();
			if (!name.isEmpty() && keywords.size() < MAX_KEYWORDS) {
				keywords.add(TaglineHint.mask(name, forbidden));
			}
		}
		return List.copyOf(keywords);
	}

	/**
	 * Personnages des têtes d'affiche, dans l'ordre du générique : sans précision entre parenthèses (« voice »), sans
	 * les rôles « lui-même », mots du titre masqués (« Amélie Poulain » dans « Le Fabuleux Destin d'Amélie Poulain »).
	 */
	private List<String> characters(JsonNode movie) {
		Set<String> title = TaglineHint.titleTerms(movie);
		Set<String> characters = new LinkedHashSet<>();
		int count = 0;
		for (JsonNode actor : movie.path("credits").path("cast")) {
			if (count++ >= comparator.castSize() || characters.size() >= MAX_CHARACTERS) {
				break;
			}
			String character = actor.path("character").asString("").replaceAll("\\s*\\([^)]*\\)", "").trim();
			if (!character.isEmpty() && !SELF_ROLES.contains(character.toLowerCase())) {
				characters.add(TaglineHint.mask(character, title));
			}
		}
		return List.copyOf(characters);
	}

	/** Photo de la tête d'affiche : premier acteur du générique qui en a une. */
	private static String leadProfile(JsonNode movie) {
		for (JsonNode actor : movie.path("credits").path("cast")) {
			String profile = text(actor.path("profile_path"));
			if (profile != null) {
				return profile;
			}
		}
		return null;
	}

	private static String text(JsonNode node) {
		String value = node.asString("");
		return value == null || value.isBlank() ? null : value;
	}

	private JsonNode mystery(LocalDate date) {
		return tmdbClient.movieWithCredits(dailyMovies.movieFor(date).getTmdbId());
	}
}
