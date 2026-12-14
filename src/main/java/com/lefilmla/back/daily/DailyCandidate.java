package com.lefilmla.back.daily;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Film qui peut être tiré comme film du jour. */
@Entity
@Table(name = "daily_candidate")
public class DailyCandidate {

	@Id
	@Column(name = "tmdb_id")
	private long tmdbId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private CandidateCategory category;

	@Column(name = "refreshed_at", nullable = false)
	private Instant refreshedAt;

	protected DailyCandidate() {
		// requis par JPA
	}

	public DailyCandidate(long tmdbId, CandidateCategory category, Instant refreshedAt) {
		this.tmdbId = tmdbId;
		this.category = category;
		this.refreshedAt = refreshedAt;
	}

	public long getTmdbId() {
		return tmdbId;
	}

	public CandidateCategory getCategory() {
		return category;
	}

	public Instant getRefreshedAt() {
		return refreshedAt;
	}
}
