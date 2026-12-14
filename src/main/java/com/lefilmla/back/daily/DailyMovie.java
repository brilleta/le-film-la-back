package com.lefilmla.back.daily;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Film d'un jour de jeu. Écrit par {@link DailyMovieRepository#insertIfAbsent} : jamais deux films pour une date. */
@Entity
@Table(name = "daily_movie")
public class DailyMovie {

	@Id
	@Column(name = "game_date")
	private LocalDate gameDate;

	@Column(name = "tmdb_id", nullable = false)
	private long tmdbId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private DailyMovieSource source;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "created_by")
	private UUID createdBy;

	protected DailyMovie() {
		// requis par JPA
	}

	public LocalDate getGameDate() {
		return gameDate;
	}

	public long getTmdbId() {
		return tmdbId;
	}

	public DailyMovieSource getSource() {
		return source;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public UUID getCreatedBy() {
		return createdBy;
	}
}
