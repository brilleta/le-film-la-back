package com.lefilmla.back.dto;

import com.lefilmla.back.entity.UserTitleStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Contenu complet d'une entrée de « Ma liste » (PUT : ce qui est absent est effacé).
 * {@code rating} : 0,5 à 5 par pas de 0,5 ; note et review seulement si {@code status = WATCHED}.
 */
public record UserTitleRequest(@NotNull(message = "Le statut est obligatoire") UserTitleStatus status, Double rating,
		@Size(max = 2000, message = "La review ne doit pas dépasser 2000 caractères") String review) {
}
