package com.lefilmla.back.daily;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Un essai. {@code previousGuesses} : films déjà proposés dans la partie, envoyés par un joueur anonyme (son état
 * est dans son navigateur) ; le back en tire le numéro de l'essai et refuse les doublons. La triche est possible et
 * acceptée pour les anonymes.
 */
public record GuessRequest(@NotNull @Positive Long tmdbId,
		@Size(max = 500) List<@NotNull @Positive Long> previousGuesses) {
}
