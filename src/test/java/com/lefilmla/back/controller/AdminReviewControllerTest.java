package com.lefilmla.back.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.config.KafkaTopics;
import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.entity.User;
import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import com.lefilmla.back.events.outbox.OutboxEvent;
import com.lefilmla.back.events.outbox.OutboxEventRepository;
import com.lefilmla.back.repository.UserTitleRepository;
import com.lefilmla.back.support.TestAuth;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminReviewControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestAuth testAuth;

	@Autowired
	private UserTitleRepository repository;

	@Autowired
	private OutboxEventRepository outbox;

	private User author;

	private UserTitle entry;

	@BeforeEach
	void setUp() {
		author = testAuth.createUser(Role.USER, AiAccess.NONE);
		Instant now = Instant.now();
		entry = new UserTitle(author.getId(), TitleType.MOVIE, ThreadLocalRandom.current().nextLong(1_000_000, 9_000_000),
				now);
		entry.apply(UserTitleStatus.WATCHED, 7, "Propos à modérer", now);
		entry.describe("Film de test", null, null);
		entry = repository.saveAndFlush(entry);
	}

	@Test
	void adminRemovesTheReviewButKeepsRatingAndStatus() throws Exception {
		User admin = testAuth.createUser(Role.ADMIN, AiAccess.GRANTED);

		TestAuth.performWithCsrf(mockMvc, delete("/api/admin/reviews/" + entry.getId()), testAuth.sessionCookie(admin))
			.andExpect(status().isNoContent());
		// Idempotent : la review a déjà disparu.
		TestAuth.performWithCsrf(mockMvc, delete("/api/admin/reviews/" + entry.getId()), testAuth.sessionCookie(admin))
			.andExpect(status().isNoContent());

		UserTitle reloaded = repository.findById(entry.getId()).orElseThrow();
		assertThat(reloaded.getReview()).isNull();
		assertThat(reloaded.getRatingHalfStars()).isEqualTo(7);
		assertThat(reloaded.getStatus()).isEqualTo(UserTitleStatus.WATCHED);

		List<OutboxEvent> events = outbox.findAll()
			.stream()
			.filter(event -> event.getTopic().equals(KafkaTopics.USER_TITLES_EVENTS))
			.filter(event -> event.getMessageKey().equals(author.getId().toString()))
			.toList();
		assertThat(events).hasSize(1);
		JsonNode payload = JsonMapper.builder().build().readTree(events.get(0).getPayload());
		assertThat(payload.path("type").asString()).isEqualTo("UPDATED");
		assertThat(payload.path("reviewed").asBoolean()).isFalse();
		assertThat(payload.path("moderatedBy").asString()).isEqualTo(admin.getId().toString());
	}

	@Test
	void unknownEntryIsNotFound() throws Exception {
		User admin = testAuth.createUser(Role.ADMIN, AiAccess.GRANTED);

		TestAuth.performWithCsrf(mockMvc, delete("/api/admin/reviews/" + UUID.randomUUID()), testAuth.sessionCookie(admin))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error").value("NOT_FOUND"));
	}

	@Test
	void onlyAdminsCanModerate() throws Exception {
		TestAuth.performWithCsrf(mockMvc, delete("/api/admin/reviews/" + entry.getId()), testAuth.sessionCookie(author))
			.andExpect(status().isForbidden());
		TestAuth.performWithCsrf(mockMvc, delete("/api/admin/reviews/" + entry.getId()))
			.andExpect(status().isUnauthorized());
		assertThat(repository.findById(entry.getId()).orElseThrow().getReview()).isEqualTo("Propos à modérer");
	}
}
