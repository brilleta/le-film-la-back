package com.lefilmla.back.service;

import com.lefilmla.back.dto.CommunityResponse;
import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.entity.UserTitleStatus;
import com.lefilmla.back.repository.CommunityReviewRow;
import com.lefilmla.back.repository.UserTitleRepository;
import com.lefilmla.back.security.AuthenticatedUser;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Avis des membres sur un titre : moyenne et compteurs pour tous, reviews pour les connectés. */
@Service
public class CommunityService {

	/** Les plus récentes ; au-delà, la fiche deviendrait un mur de texte (pagination à prévoir si besoin). */
	static final int MAX_REVIEWS = 50;

	private final UserTitleRepository repository;

	public CommunityService(UserTitleRepository repository) {
		this.repository = repository;
	}

	@Transactional(readOnly = true)
	public CommunityResponse community(AuthenticatedUser principal, TitleType type, long tmdbId) {
		long ratingCount = repository.countByMediaTypeAndTmdbIdAndRatingHalfStarsNotNull(type, tmdbId);
		Double averageHalfStars = ratingCount == 0 ? null : repository.averageHalfStars(type, tmdbId);
		List<CommunityResponse.Review> reviews = principal == null ? null
				: repository.findReviews(type, tmdbId, PageRequest.of(0, MAX_REVIEWS))
					.stream()
					.map(row -> toReview(row, principal))
					.toList();
		return new CommunityResponse(repository.countByMediaTypeAndTmdbIdAndStatus(type, tmdbId, UserTitleStatus.WATCHED),
				ratingCount, averageHalfStars == null ? null : Math.round(averageHalfStars / 2 * 10) / 10.0,
				repository.countByMediaTypeAndTmdbIdAndReviewNotNull(type, tmdbId), reviews);
	}

	private static CommunityResponse.Review toReview(CommunityReviewRow row, AuthenticatedUser principal) {
		return new CommunityResponse.Review(row.id(), row.username(),
				row.ratingHalfStars() == null ? null : row.ratingHalfStars() / 2.0, row.review(), row.updatedAt(),
				row.userId().equals(principal.id()));
	}
}
