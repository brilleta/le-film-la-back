package com.lefilmla.back.daily;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Un essai. {@code previousGuesses} et {@code jokers} : films déjà proposés et jokers pris dans la partie, envoyés par
 * un joueur anonyme (son état est dans son navigateur) ; le back en tire le numéro de l'essai, refuse les doublons et
 * retire les jokers du score. La triche est possible et acceptée pour les anonymes.
 */
public record GuessRequest(@NotNull @Positive Long tmdbId,
		@Size(max = 500) List<@NotNull @Positive Long> previousGuesses, @Size(max = 20) List<@NotNull Joker> jokers) {

	public GuessRequest(Long tmdbId, List<Long> previousGuesses) {
		this(tmdbId, previousGuesses, null);
	}
}
