package com.lefilmla.back.daily;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** Compteurs d'un jour de jeu ; écrits seulement par {@link DailyGlobalStatsRepository#add}, lus ici. */
@Entity
@Table(name = "daily_game_stats")
public class DailyGameStats {

	@Id
	private LocalDate gameDate;

	private int played;

	private int won;

	private long totalGuesses;

	@Column(columnDefinition = "jsonb")
	private String guessDistribution;

	private Instant updatedAt;

	protected DailyGameStats() {
		// requis par JPA
	}

	public LocalDate getGameDate() {
		return gameDate;
	}

	public int getPlayed() {
		return played;
	}

	public int getWon() {
		return won;
	}

	public long getTotalGuesses() {
		return totalGuesses;
	}

	public String getGuessDistribution() {
		return guessDistribution;
	}
}
