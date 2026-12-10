package com.lefilmla.back.dto;

import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import java.time.Instant;

/** Entrée de « Ma liste » ; {@code type} au format TMDB ({@code movie} ou {@code tv}), {@code rating} de 0,5 à 5. */
public record UserTitleResponse(String type, long tmdbId, String title, String posterPath, String releaseDate,
		UserTitleStatus status, Double rating, String review, Instant addedAt, Instant updatedAt, Instant watchedAt) {

	public static UserTitleResponse from(UserTitle entry) {
		Integer halfStars = entry.getRatingHalfStars();
		return new UserTitleResponse(entry.getMediaType().tmdbName(), entry.getTmdbId(), entry.getTitle(),
				entry.getPosterPath(), entry.getReleaseDate(), entry.getStatus(),
				halfStars == null ? null : halfStars / 2.0, entry.getReview(), entry.getCreatedAt(),
				entry.getUpdatedAt(), entry.getWatchedAt());
	}
}
