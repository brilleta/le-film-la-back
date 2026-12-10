package com.lefilmla.back.entity;

import com.lefilmla.back.dto.TitleType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Un titre de « Ma liste ». Note en demi-étoiles (1 à 10), note et review seulement pour un titre vu. */
@Entity
@Table(name = "user_titles")
public class UserTitle {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "media_type", nullable = false, updatable = false)
	private TitleType mediaType;

	@Column(name = "tmdb_id", nullable = false, updatable = false)
	private long tmdbId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private UserTitleStatus status;

	@Column(name = "rating")
	private Integer ratingHalfStars;

	private String review;

	@Column(nullable = false)
	private String title;

	@Column(name = "poster_path")
	private String posterPath;

	@Column(name = "release_date")
	private String releaseDate;

	@Column(name = "watched_at")
	private Instant watchedAt;

	// Horodatages posés par le service (horloge injectable), pas par Hibernate.
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected UserTitle() {
		// requis par JPA
	}

	public UserTitle(UUID userId, TitleType mediaType, long tmdbId, Instant now) {
		this.userId = userId;
		this.mediaType = mediaType;
		this.tmdbId = tmdbId;
		this.createdAt = now;
	}

	/** Remplace le contenu de l'entrée (sémantique PUT) ; vrai si quelque chose a changé. */
	public boolean apply(UserTitleStatus status, Integer ratingHalfStars, String review, Instant now) {
		boolean changed = status != this.status || !Objects.equals(ratingHalfStars, this.ratingHalfStars)
				|| !Objects.equals(review, this.review);
		if (status == UserTitleStatus.WATCHED && this.status != UserTitleStatus.WATCHED) {
			this.watchedAt = now;
		}
		else if (status != UserTitleStatus.WATCHED) {
			this.watchedAt = null;
		}
		this.status = status;
		this.ratingHalfStars = ratingHalfStars;
		this.review = review;
		if (changed) {
			this.updatedAt = now;
		}
		return changed;
	}

	/** Copie de TMDB, rafraîchie à chaque écriture (un titre peut être traduit ou changer d'affiche). */
	public void describe(String title, String posterPath, String releaseDate) {
		this.title = title;
		this.posterPath = posterPath;
		this.releaseDate = releaseDate;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public TitleType getMediaType() {
		return mediaType;
	}

	public long getTmdbId() {
		return tmdbId;
	}

	public UserTitleStatus getStatus() {
		return status;
	}

	public Integer getRatingHalfStars() {
		return ratingHalfStars;
	}

	public String getReview() {
		return review;
	}

	public String getTitle() {
		return title;
	}

	public String getPosterPath() {
		return posterPath;
	}

	public String getReleaseDate() {
		return releaseDate;
	}

	public Instant getWatchedAt() {
		return watchedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
