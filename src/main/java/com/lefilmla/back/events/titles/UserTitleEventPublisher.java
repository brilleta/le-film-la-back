package com.lefilmla.back.events.titles;

import com.lefilmla.back.config.KafkaTopics;
import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import com.lefilmla.back.events.outbox.Outbox;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Dépose les événements de « Ma liste » dans l'outbox, dans la transaction appelante ; clé = utilisateur. */
@Component
public class UserTitleEventPublisher {

	private final Outbox outbox;

	public UserTitleEventPublisher(Outbox outbox) {
		this.outbox = outbox;
	}

	/** Ajout ou modification : l'état publié est celui de l'entrée après écriture. */
	public void saved(UserTitleEventType type, UserTitle entry, UserTitleStatus previousStatus, Instant now) {
		saved(type, entry, previousStatus, now, null);
	}

	/** Review supprimée par un admin : l'événement garde la trace du modérateur. */
	public void moderated(UserTitle entry, UUID admin, Instant now) {
		saved(UserTitleEventType.UPDATED, entry, entry.getStatus(), now, admin);
	}

	private void saved(UserTitleEventType type, UserTitle entry, UserTitleStatus previousStatus, Instant now,
			UUID moderatedBy) {
		Integer halfStars = entry.getRatingHalfStars();
		append(new UserTitleEvent(UserTitleEvent.SCHEMA_VERSION, UUID.randomUUID(), type, entry.getUserId(),
				entry.getMediaType().tmdbName(), entry.getTmdbId(), previousStatus, entry.getStatus(),
				halfStars == null ? null : halfStars / 2.0, entry.getReview() != null, now, moderatedBy));
	}

	public void removed(UserTitle entry, Instant now) {
		append(new UserTitleEvent(UserTitleEvent.SCHEMA_VERSION, UUID.randomUUID(), UserTitleEventType.REMOVED,
				entry.getUserId(), entry.getMediaType().tmdbName(), entry.getTmdbId(), entry.getStatus(), null, null,
				false, now, null));
	}

	private void append(UserTitleEvent event) {
		outbox.append(KafkaTopics.USER_TITLES_EVENTS, event.userId().toString(), event.eventId(), event.type().name(),
				event, event.occurredAt());
	}
}
