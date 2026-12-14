package com.lefilmla.back.daily;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Paliers des indices, en nombre d'essais déjà faits : slogan, affiche très floue (niveau 1), affiche moins floue
 * (niveau 2).
 *
 * @param posterWidths largeur de l'image servie pour chaque niveau (index 0 = niveau 1)
 * @param posterSource préfixe des affiches TMDB, en petite taille (l'image est de toute façon réduite)
 */
@ConfigurationProperties("daily.hints")
public record HintProperties(int taglineAt, int posterAt, int sharperPosterAt, List<Integer> posterWidths,
		String posterSource) {

	/** Niveau d'affiche débloqué après {@code attempts} essais : 0 (aucune), 1 ou 2. */
	public int posterLevel(int attempts) {
		return attempts >= sharperPosterAt ? 2 : attempts >= posterAt ? 1 : 0;
	}

	/** Palier suivant, ou null s'ils sont tous débloqués. */
	public Integer nextHintAt(int attempts) {
		for (int threshold : List.of(taglineAt, posterAt, sharperPosterAt)) {
			if (attempts < threshold) {
				return threshold;
			}
		}
		return null;
	}

	public int posterWidth(int level) {
		return posterWidths.get(level - 1);
	}
}
