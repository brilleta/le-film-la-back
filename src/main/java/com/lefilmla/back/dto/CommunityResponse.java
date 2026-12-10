package com.lefilmla.back.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Avis des membres sur un titre. Compteurs et moyenne (0,5 à 5, arrondie au dixième, null sans note) visibles par
 * tous ; {@code reviews} est null pour un visiteur non connecté (il voit seulement {@code reviewCount}).
 */
public record CommunityResponse(long watchedCount, long ratingCount, Double averageRating, long reviewCount,
		List<Review> reviews) {

	/** {@code id} : identifiant de l'entrée (modération) ; {@code mine} : écrite par l'utilisateur connecté. */
	public record Review(UUID id, String author, Double rating, String review, Instant updatedAt, boolean mine) {
	}
}
