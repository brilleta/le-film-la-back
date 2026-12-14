package com.lefilmla.back.exception;

/** Ressource inexistante ou pas encore accessible (date de jeu future) : 404 {@code NOT_FOUND}. */
public class NotFoundException extends RuntimeException {

	public NotFoundException(String message) {
		super(message);
	}
}
