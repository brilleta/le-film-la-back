package com.lefilmla.back.daily;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Joker demandé. {@code attempts} et {@code jokers} (déjà pris) viennent d'un joueur anonyme, dont l'état est dans
 * son navigateur ; ignorés pour un connecté, dont la partie en base fait foi (le front ne les envoie pas). Facultatifs :
 * Jackson 3 refuse un champ primitif absent, d'où {@code Integer}.
 */
public record JokerRequest(@NotNull Joker joker, @Min(0) @Max(10_000) Integer attempts,
		@Size(max = 20) List<@NotNull Joker> jokers) {

	/** Essais faits selon un anonyme, 0 s'il ne les a pas envoyés. */
	public int attemptsOrZero() {
		return attempts == null ? 0 : attempts;
	}
}
