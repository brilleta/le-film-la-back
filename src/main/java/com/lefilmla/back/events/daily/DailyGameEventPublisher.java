package com.lefilmla.back.events.daily;

import com.lefilmla.back.config.KafkaTopics;
import com.lefilmla.back.events.outbox.Outbox;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dépose les fins de partie dans l'outbox : dans la transaction de la partie pour un connecté, dans sa propre
 * transaction pour un anonyme (rien d'autre n'est écrit).
 */
@Component
public class DailyGameEventPublisher {

	private final Outbox outbox;

	private final Clock clock;

	public DailyGameEventPublisher(Outbox outbox, Clock clock) {
		this.outbox = outbox;
		this.clock = clock;
	}

	@Transactional
	public void finished(LocalDate gameDate, boolean found, int attempts, int score, boolean loggedIn) {
		var event = new DailyGameFinishedEvent(DailyGameFinishedEvent.SCHEMA_VERSION, UUID.randomUUID(), gameDate,
				found, attempts, score, loggedIn, clock.instant());
		outbox.append(KafkaTopics.DAILY_GAME_EVENTS, gameDate.toString(), event.eventId(), DailyGameFinishedEvent.TYPE,
				event, event.occurredAt());
	}
}
