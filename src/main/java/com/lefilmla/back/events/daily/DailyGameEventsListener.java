package com.lefilmla.back.events.daily;

import com.lefilmla.back.config.KafkaTopics;
import com.lefilmla.back.daily.DailyGlobalStatsService;
import com.lefilmla.back.events.InvalidEventException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consomme {@code daily-game.events} pour tenir les statistiques globales de chaque jour. Idempotent : un
 * événement relivré n'est pas recompté. Un message invalide part en DLT sans nouvelle tentative.
 */
@Component
public class DailyGameEventsListener {

	public static final String GROUP_ID = "le-film-la-back.daily-game-stats";

	private static final Logger log = LoggerFactory.getLogger(DailyGameEventsListener.class);

	private final JsonMapper jsonMapper;

	private final DailyGlobalStatsService statsService;

	public DailyGameEventsListener(JsonMapper jsonMapper, DailyGlobalStatsService statsService) {
		this.jsonMapper = jsonMapper;
		this.statsService = statsService;
	}

	@KafkaListener(topics = KafkaTopics.DAILY_GAME_EVENTS, groupId = GROUP_ID)
	public void onEvent(ConsumerRecord<String, String> record) {
		DailyGameFinishedEvent event = parse(record);
		boolean recorded = statsService.record(event);
		log.debug("Stats du film du jour : événement {} du {} {}", event.eventId(), event.gameDate(),
				recorded ? "compté" : "doublon ignoré");
	}

	DailyGameFinishedEvent parse(ConsumerRecord<String, String> record) {
		DailyGameFinishedEvent event;
		try {
			event = jsonMapper.readValue(record.value(), DailyGameFinishedEvent.class);
		}
		catch (JacksonException ex) {
			throw new InvalidEventException("Payload illisible (offset " + record.offset() + ")", ex);
		}
		if (event == null || event.eventId() == null || event.gameDate() == null || event.occurredAt() == null
				|| event.attempts() < 0 || (event.found() && event.attempts() < 1)) {
			throw new InvalidEventException("Événement incomplet (offset " + record.offset() + ")");
		}
		return event;
	}
}
