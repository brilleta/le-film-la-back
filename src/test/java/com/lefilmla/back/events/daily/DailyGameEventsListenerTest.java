package com.lefilmla.back.events.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.lefilmla.back.daily.DailyGlobalStatsService;
import com.lefilmla.back.events.InvalidEventException;
import java.time.LocalDate;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DailyGameEventsListenerTest {

	private final DailyGameEventsListener listener = new DailyGameEventsListener(JsonMapper.builder().build(),
			mock(DailyGlobalStatsService.class));

	private static ConsumerRecord<String, String> record(String value) {
		return new ConsumerRecord<>("daily-game.events", 0, 42, "2026-12-14", value);
	}

	@Test
	void readsAFullEvent() {
		DailyGameFinishedEvent event = listener.parse(record("""
				{"schemaVersion":1,"eventId":"7b0c2a0e-5f8e-4d5e-9a57-3f1f8a4c1e11","gameDate":"2026-12-14",
				 "found":true,"attempts":4,"score":775,"loggedIn":false,"occurredAt":"2026-12-14T10:00:00Z"}"""));

		assertThat(event.gameDate()).isEqualTo(LocalDate.of(2026, 12, 14));
		assertThat(event.found()).isTrue();
		assertThat(event.attempts()).isEqualTo(4);
	}

	@Test
	void unreadableOrIncompleteEventsGoToTheDeadLetterTopic() {
		assertThatThrownBy(() -> listener.parse(record("pas du json"))).isInstanceOf(InvalidEventException.class);
		assertThatThrownBy(() -> listener.parse(record("""
				{"schemaVersion":1,"eventId":"7b0c2a0e-5f8e-4d5e-9a57-3f1f8a4c1e11","found":true,"attempts":4,
				 "occurredAt":"2026-12-14T10:00:00Z"}"""))).isInstanceOf(InvalidEventException.class);
		assertThatThrownBy(() -> listener.parse(record("""
				{"schemaVersion":1,"eventId":"7b0c2a0e-5f8e-4d5e-9a57-3f1f8a4c1e11","gameDate":"2026-12-14",
				 "found":true,"attempts":0,"occurredAt":"2026-12-14T10:00:00Z"}"""))).isInstanceOf(InvalidEventException.class);
	}
}
