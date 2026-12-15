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
import org.hibernate.annotations.ColumnTransformer;

/**
 * Partie d'un joueur connecté. Créée par {@link DailyGameRepository#insertIfAbsent} (une seule par joueur et par
 * jour), modifiée sous verrou ({@link DailyGameRepository#findForUpdate}).
 */
@Entity
@Table(name = "daily_game")
public class DailyGame {

	@Id
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "game_date", nullable = false, updatable = false)
	private LocalDate gameDate;

	/** Liste JSON de {@link GuessResult}, du plus ancien au plus récent (sérialisée par le service). */
	@Column(nullable = false, columnDefinition = "jsonb")
	@ColumnTransformer(write = "?::jsonb")
	private String guesses;

	@Column(nullable = false)
	private int attempts;

	/** Liste JSON de {@link JokerUse}, dans l'ordre où ils ont été pris (sérialisée par le service). */
	@Column(nullable = false, columnDefinition = "jsonb")
	@ColumnTransformer(write = "?::jsonb")
	private String jokers;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private GameStatus status;

	private Integer score;

	@Column(nullable = false, updatable = false)
	private boolean archive;

	@Column(name = "started_at", nullable = false, updatable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	protected DailyGame() {
		// requis par JPA
	}

	/** Partie terminée, pour les tests de statistiques. */
	DailyGame(LocalDate gameDate, GameStatus status, int attempts) {
		this.gameDate = gameDate;
		this.status = status;
		this.attempts = attempts;
	}

	public boolean isFinished() {
		return status != GameStatus.IN_PROGRESS;
	}

	/** Nouvel état après un essai ; {@code score} non null si l'essai a trouvé le film. */
	void recordGuess(String guesses, int attempts, Integer score, Instant now) {
		this.guesses = guesses;
		this.attempts = attempts;
		if (score != null) {
			finish(GameStatus.WON, score, now);
		}
	}

	void recordJokers(String jokers) {
		this.jokers = jokers;
	}

	void finish(GameStatus status, int score, Instant now) {
		this.status = status;
		this.score = score;
		this.finishedAt = now;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public LocalDate getGameDate() {
		return gameDate;
	}

	public String getGuesses() {
		return guesses;
	}

	public String getJokers() {
		return jokers;
	}

	public int getAttempts() {
		return attempts;
	}

	public GameStatus getStatus() {
		return status;
	}

	public Integer getScore() {
		return score;
	}

	public boolean isArchive() {
		return archive;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public Instant getFinishedAt() {
		return finishedAt;
	}
}
