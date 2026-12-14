package com.lefilmla.back.dto;

import jakarta.validation.constraints.NotBlank;

/** Confirmation de la suppression de compte : le mot de passe, pour qu'une session restée ouverte ne suffise pas. */
public record DeleteAccountRequest(@NotBlank String password) {
}
