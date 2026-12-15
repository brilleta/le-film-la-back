package com.lefilmla.back.daily;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Joker demandé. {@code attempts} et {@code jokers} (déjà pris) viennent d'un joueur anonyme, dont l'état est dans
 * son navigateur ; ignorés pour un connecté, dont la partie en base fait foi.
 */
public record JokerRequest(@NotNull Joker joker, @Min(0) @Max(10_000) int attempts,
		@Size(max = 20) List<@NotNull Joker> jokers) {
}
