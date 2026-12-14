package com.lefilmla.back.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.client.TmdbClient;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** {@code DELETE /api/auth/me} : tout ce qui concerne la personne disparaît, rien d'autre. */
@SpringBootTest(properties = "rate-limit.auth.capacity=1000")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountDeletionControllerTest {

	private static final String AUTH_COOKIE = "auth_token";

	private static final String CSRF_COOKIE = "XSRF-TOKEN";

	private static final String CSRF_HEADER = "X-XSRF-TOKEN";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	@MockitoBean
	private TmdbClient tmdbClient;

	@Test
	void deletesAccountAndEverythingAboutIt() throws Exception {
		String email = uniqueEmail();
		Account alice = register(email);
		Account bob = register(uniqueEmail());
		seedData(alice.id());
		seedData(bob.id());

		MvcResult result = withCsrf(deleteAccount("motdepasse"), alice.session())
			.andExpect(status().isNoContent())
			.andReturn();

		Cookie cleared = result.getResponse().getCookie(AUTH_COOKIE);
		assertThat(cleared.getValue()).isEmpty();
		assertThat(cleared.getMaxAge()).isZero();
		assertThat(rows(alice.id())).containsExactly(0, 0, 0, 0, 0);
		// Les données des autres ne bougent pas
		assertThat(rows(bob.id())).containsExactly(1, 1, 1, 1, 1);
		// L'ancien cookie ne vaut plus rien, et on ne peut plus se connecter
		mockMvc.perform(get("/api/auth/me").cookie(alice.session())).andExpect(status().isUnauthorized());
		withCsrf(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"motdepasse\"}".formatted(email)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void wrongPasswordIs403AndKeepsTheAccount() throws Exception {
		Account alice = register(uniqueEmail());

		withCsrf(deleteAccount("mauvais-mdp"), alice.session())
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error").value("INVALID_PASSWORD"));

		mockMvc.perform(get("/api/auth/me").cookie(alice.session())).andExpect(status().isOk());
	}

	@Test
	void requiresSessionPasswordAndCsrf() throws Exception {
		withCsrf(deleteAccount("motdepasse"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));

		Account alice = register(uniqueEmail());
		withCsrf(deleteAccount(""), alice.session()).andExpect(status().isBadRequest());
		mockMvc.perform(deleteAccount("motdepasse").cookie(alice.session()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error").value("CSRF_INVALID"));
	}

	/** Une ligne dans chaque table qui parle de la personne ; outbox déjà publiée pour que le relais l'ignore. */
	private void seedData(UUID userId) {
		jdbc.update("""
				insert into user_titles (id, user_id, media_type, tmdb_id, status, title, created_at, updated_at)
				values (gen_random_uuid(), ?, 'MOVIE', 603, 'WANT_TO_WATCH', 'Matrix', now(), now())""", userId);
		jdbc.update("""
				insert into daily_game (user_id, game_date, status, archive, started_at)
				values (?, current_date, 'IN_PROGRESS', false, now())""", userId);
		jdbc.update("""
				insert into ai_access_history (event_id, user_id, event_type, previous_status, new_status,
				                               occurred_at, recorded_at)
				values (gen_random_uuid(), ?, 'REQUESTED', 'NONE', 'PENDING', now(), now())""", userId);
		jdbc.update("""
				insert into outbox_events (event_id, topic, message_key, event_type, payload, created_at, published_at)
				values (gen_random_uuid(), 'ai-access.events', ?, 'REQUESTED', '{}', now(), now())""",
				userId.toString());
	}

	/** users, user_titles, daily_game, ai_access_history, outbox_events concernant la personne. */
	private Integer[] rows(UUID userId) {
		return Stream.of("select count(*) from users where id = ?",
				"select count(*) from user_titles where user_id = ?",
				"select count(*) from daily_game where user_id = ?",
				"select count(*) from ai_access_history where user_id = ?",
				"select count(*) from outbox_events where message_key = ?::text")
			.map(sql -> jdbc.queryForObject(sql, Integer.class, userId))
			.toArray(Integer[]::new);
	}

	private record Account(UUID id, Cookie session) {
	}

	private Account register(String email) throws Exception {
		String username = "user" + UUID.randomUUID().toString().substring(0, 12);
		MvcResult result = withCsrf(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"username\":\"%s\",\"password\":\"motdepasse\"}".formatted(email, username)))
			.andExpect(status().isCreated())
			.andReturn();
		UUID id = jdbc.queryForObject("select id from users where email = ?", UUID.class, email);
		return new Account(id, result.getResponse().getCookie(AUTH_COOKIE));
	}

	private static MockHttpServletRequestBuilder deleteAccount(String password) {
		return delete("/api/auth/me").contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"%s\"}".formatted(password));
	}

	/** Reproduit le front : lit le cookie XSRF-TOKEN puis le renvoie dans le header X-XSRF-TOKEN. */
	private ResultActions withCsrf(MockHttpServletRequestBuilder request, Cookie... cookies) throws Exception {
		Cookie csrf = mockMvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie(CSRF_COOKIE);
		Cookie[] all = Stream.concat(Stream.of(cookies), Stream.of(csrf)).toArray(Cookie[]::new);
		return mockMvc.perform(request.cookie(all).header(CSRF_HEADER, csrf.getValue()));
	}

	private static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}
}
