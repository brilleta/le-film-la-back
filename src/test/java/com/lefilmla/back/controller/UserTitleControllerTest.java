package com.lefilmla.back.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.config.KafkaTopics;
import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.entity.User;
import com.lefilmla.back.events.outbox.OutboxEvent;
import com.lefilmla.back.events.outbox.OutboxEventRepository;
import com.lefilmla.back.exception.TmdbNotFoundException;
import com.lefilmla.back.support.TestAuth;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserTitleControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestAuth testAuth;

	@Autowired
	private OutboxEventRepository outbox;

	@MockitoBean
	private TmdbClient tmdbClient;

	private User user;

	private Cookie session;

	@BeforeEach
	void setUp() {
		user = testAuth.createUser(Role.USER, AiAccess.NONE);
		session = testAuth.sessionCookie(user);
		when(tmdbClient.details(TitleType.MOVIE, 550)).thenReturn(JsonMapper.builder().build().readTree("""
				{"id":550,"title":"Fight Club","poster_path":"/fc.jpg","release_date":"1999-10-15"}
				"""));
		when(tmdbClient.details(TitleType.MOVIE, 999999)).thenThrow(new TmdbNotFoundException());
	}

	private ResultActions save(Cookie cookie, String path, String body) throws Exception {
		return TestAuth.performWithCsrf(mockMvc,
				put("/api/me/titles/" + path).contentType(MediaType.APPLICATION_JSON).content(body), cookie);
	}

	private List<OutboxEvent> userEvents() {
		return outbox.findAll()
			.stream()
			.filter(event -> event.getTopic().equals(KafkaTopics.USER_TITLES_EVENTS))
			.filter(event -> event.getMessageKey().equals(user.getId().toString()))
			.toList();
	}

	@Test
	void fullLifecycleOfATitle() throws Exception {
		save(session, "movie/550", "{\"status\":\"WANT_TO_WATCH\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.type").value("movie"))
			.andExpect(jsonPath("$.tmdbId").value(550))
			.andExpect(jsonPath("$.title").value("Fight Club"))
			.andExpect(jsonPath("$.status").value("WANT_TO_WATCH"))
			.andExpect(jsonPath("$.rating").isEmpty());

		save(session, "movie/550", "{\"status\":\"WATCHED\",\"rating\":4.5,\"review\":\"Première règle : en parler.\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.rating").value(4.5))
			.andExpect(jsonPath("$.watchedAt").isNotEmpty());

		mockMvc.perform(get("/api/me/titles/movie/550").cookie(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.review").value("Première règle : en parler."));
		mockMvc.perform(get("/api/me/titles").param("status", "WATCHED").cookie(session))
			.andExpect(jsonPath("$.length()").value(1));
		mockMvc.perform(get("/api/me/titles").param("status", "WANT_TO_WATCH").cookie(session))
			.andExpect(jsonPath("$.length()").value(0));

		TestAuth.performWithCsrf(mockMvc, delete("/api/me/titles/movie/550"), session)
			.andExpect(status().isNoContent());
		TestAuth.performWithCsrf(mockMvc, delete("/api/me/titles/movie/550"), session)
			.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/me/titles/movie/550").cookie(session))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error").value("NOT_FOUND"));

		// Ajout, passage en vu, retrait : trois événements dans l'outbox, sans le texte de la review.
		List<OutboxEvent> events = userEvents();
		assertThat(events).extracting(OutboxEvent::getEventType).containsExactlyInAnyOrder("ADDED", "UPDATED", "REMOVED");
		assertThat(events).allSatisfy(event -> assertThat(event.getPayload()).doesNotContain("Première règle"));
		assertThat(events).anySatisfy(event -> assertThat(
				JsonMapper.builder().build().readTree(event.getPayload()).path("reviewed").asBoolean()).isTrue());
	}

	@Test
	void listsAreSeparatedBetweenUsers() throws Exception {
		save(session, "movie/550", "{\"status\":\"WATCHED\"}").andExpect(status().isOk());
		Cookie other = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));

		mockMvc.perform(get("/api/me/titles").cookie(other)).andExpect(jsonPath("$.length()").value(0));
		mockMvc.perform(get("/api/me/titles/movie/550").cookie(other)).andExpect(status().isNotFound());
	}

	@Test
	void invalidRequestsAreRejected() throws Exception {
		save(session, "movie/550", "{\"status\":\"WATCHED\",\"rating\":4.2}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.message").value("La note doit aller de 0,5 à 5 par demi-étoile"));
		save(session, "movie/550", "{\"rating\":4}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("Le statut est obligatoire"));
		save(session, "movie/550", "{\"status\":\"WATCHED\",\"review\":\"" + "a".repeat(2001) + "\"}")
			.andExpect(status().isBadRequest());
		save(session, "movie/999999", "{\"status\":\"WATCHED\"}")
			.andExpect(status().isNotFound());
		assertThat(userEvents()).isEmpty();
	}

	@Test
	void requiresAuthenticationAndCsrf() throws Exception {
		mockMvc.perform(get("/api/me/titles")).andExpect(status().isUnauthorized());
		TestAuth.performWithCsrf(mockMvc, put("/api/me/titles/movie/550").contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"WATCHED\"}")).andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/me/titles/movie/550").cookie(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"WATCHED\"}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error").value("CSRF_INVALID"));
	}
}
