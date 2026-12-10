package com.lefilmla.back.repository;

import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserTitleRepository extends JpaRepository<UserTitle, UUID> {

	Optional<UserTitle> findByUserIdAndMediaTypeAndTmdbId(UUID userId, TitleType mediaType, long tmdbId);

	List<UserTitle> findByUserIdOrderByUpdatedAtDesc(UUID userId);

	List<UserTitle> findByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, UserTitleStatus status);

	long countByMediaTypeAndTmdbIdAndStatus(TitleType mediaType, long tmdbId, UserTitleStatus status);

	long countByMediaTypeAndTmdbIdAndRatingHalfStarsNotNull(TitleType mediaType, long tmdbId);

	long countByMediaTypeAndTmdbIdAndReviewNotNull(TitleType mediaType, long tmdbId);

	/** Moyenne des notes en demi-étoiles (1 à 10), null si personne n'a noté. */
	@Query("select avg(t.ratingHalfStars) from UserTitle t where t.mediaType = :type and t.tmdbId = :tmdbId")
	Double averageHalfStars(@Param("type") TitleType mediaType, @Param("tmdbId") long tmdbId);

	@Query("""
			select new com.lefilmla.back.repository.CommunityReviewRow(t.id, t.userId, u.username, t.ratingHalfStars,
				t.review, t.updatedAt)
			from UserTitle t join User u on u.id = t.userId
			where t.mediaType = :type and t.tmdbId = :tmdbId and t.review is not null
			order by t.updatedAt desc
			""")
	List<CommunityReviewRow> findReviews(@Param("type") TitleType mediaType, @Param("tmdbId") long tmdbId,
			Pageable page);
}
