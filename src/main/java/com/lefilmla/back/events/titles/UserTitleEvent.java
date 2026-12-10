package com.lefilmla.back.events.titles;

import com.lefilmla.back.entity.UserTitleStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Événement publié sur {@code user-titles.events} à chaque changement de « Ma liste » : base des futures
 * recommandations. Le texte de la review n'y figure pas ({@code reviewed} suffit à un consommateur).
 * {@code status} et {@code rating} sont null pour {@code REMOVED} ; {@code previousStatus} est null pour {@code ADDED}.
 * {@code moderatedBy} : admin qui a supprimé la review ({@code UPDATED}), null pour un changement fait par l'utilisateur.
 */
public record UserTitleEvent(int schemaVersion, UUID eventId, UserTitleEventType type, UUID userId, String mediaType,
		long tmdbId, UserTitleStatus previousStatus, UserTitleStatus status, Double rating, boolean reviewed,
		Instant occurredAt, UUID moderatedBy) {

	public static final int SCHEMA_VERSION = 1;
}
