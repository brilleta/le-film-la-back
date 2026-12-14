package com.lefilmla.back.daily;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ForceMovieRequest(@NotNull @Positive Long tmdbId) {
}
