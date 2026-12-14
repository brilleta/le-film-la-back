package com.lefilmla.back.daily;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Partie anonyme du jour rattachée au compte à la connexion : films proposés dans l'ordre (le plus ancien d'abord)
 * et abandon éventuel. Le back recalcule tout (comparaisons, statut, score) : il ne croit que la liste des films.
 */
public record ImportRequest(@NotEmpty @Size(max = 100) List<@NotNull @Positive Long> guesses, boolean gaveUp) {
}
