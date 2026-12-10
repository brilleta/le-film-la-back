package com.lefilmla.back.repository;

import java.time.Instant;
import java.util.UUID;

/** Review d'un titre avec le pseudo de son auteur (jointure sur users). */
public record CommunityReviewRow(UUID id, UUID userId, String username, Integer ratingHalfStars, String review,
		Instant updatedAt) {
}
