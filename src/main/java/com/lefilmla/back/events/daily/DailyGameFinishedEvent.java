package com.lefilmla.back.events.daily;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Fin d'une partie du film du jour (gagnée ou abandonnée), publiée sur {@code daily-game.events} ; clé = date de
 * jeu. Anonyme : aucun identifiant de joueur ni de film. Les parties jouées en archive ne sont pas publiées.
 *
 * @param attempts essais faits (celui qui trouve compris)
 * @param loggedIn partie d'un joueur connecté
 */
public record DailyGameFinishedEvent(int schemaVersion, UUID eventId, LocalDate gameDate, boolean found,
		int attempts, int score, boolean loggedIn, Instant occurredAt) {

	public static final int SCHEMA_VERSION = 1;

	public static final String TYPE = "DailyGameFinished";
}
