package com.lefilmla.back.daily;

import java.util.List;

/** Un essai comparé au film mystère. */
public record GuessResult(DailyMovieRef movie, List<Criterion> criteria, boolean found) {
}
