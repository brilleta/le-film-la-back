package com.lefilmla.back.daily;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Partie anonyme du jour rattachée au compte à la connexion : films proposés dans l'ordre (le plus ancien d'abord)
 * et abandon éventuel, jokers pris. Le back recalcule tout (comparaisons, statut, score) : il ne croit que la liste
 * des films, et ne garde que les jokers que le nombre d'essais permettait, au prix du moment.
 */
public record ImportRequest(@NotEmpty @Size(max = 100) List<@NotNull @Positive Long> guesses, boolean gaveUp,
		@Size(max = 20) List<@NotNull Joker> jokers) {

	public ImportRequest(List<Long> guesses, boolean gaveUp) {
		this(guesses, gaveUp, null);
	}
}
