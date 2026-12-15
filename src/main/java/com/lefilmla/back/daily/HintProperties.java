package com.lefilmla.back.daily;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Images des indices.
 *
 * @param imageBase préfixe des images TMDB (taille ajoutée par {@link JokerHints})
 */
@ConfigurationProperties("daily.hints")
public record HintProperties(String imageBase) {
}
