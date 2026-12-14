package com.lefilmla.back.daily;

/** Film tel que le front l'affiche : essai, résultat d'autocomplétion, ou film du jour une fois révélé. */
public record DailyMovieRef(long tmdbId, String title, Integer year, String posterPath) {

	static DailyMovieRef of(MovieFacts facts) {
		return new DailyMovieRef(facts.id(), facts.title(), facts.year(), facts.posterPath());
	}
}
