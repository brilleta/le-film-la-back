package com.lefilmla.back.daily;

/** Aucun film n'a pu être tiré (liste de candidats vide ou épuisée) : réponse 503. */
public class DailyMovieUnavailableException extends RuntimeException {

	public DailyMovieUnavailableException(String message) {
		super(message);
	}
}
