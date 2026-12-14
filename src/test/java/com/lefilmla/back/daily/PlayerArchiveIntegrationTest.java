package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.support.TestAuth;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.node.ObjectNode;

/** Archives d'un joueur : tous les jours passés avec l'état de ses parties, sans jamais de film ni de jour futur. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PlayerArchiveIntegrationTest {

	private static final long MYSTERY_ID = 987_654_321L;

	private static final String MYSTERY_TITLE = "Titre Mystère Introuvable";

	@Autowired
	MockMvc mockMvc;

	@Autowired
	TestAuth testAuth;

	@Autowired
	DailyMovieRepository movies;

	@Autowired
	DailyCalendar calendar;

	@MockitoBean
	TmdbClient tmdbClient;

	private LocalDate today;

	private Cookie session;

	@BeforeEach
	void setUp() {
		today = calendar.today();
		movies.deleteAll();
		for (int daysAgo = 0; daysAgo < 3; daysAgo++) {
			movies.insertIfAbsent(today.minusDays(daysAgo), MYSTERY_ID, "AUTO", Instant.now(), null);
		}
		ObjectNode mystery = ComparisonTestData.movie(MYSTERY_ID);
		mystery.put("title", MYSTERY_TITLE);
		when(tmdbClient.movieWithCredits(anyLong()))
			.thenAnswer(invocation -> ComparisonTestData.movie(invocation.getArgument(0)));
		when(tmdbClient.movieWithCredits(MYSTERY_ID)).thenReturn(mystery);
		session = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
	}

	private void guess(LocalDate date, long tmdbId) throws Exception {
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/" + date + "/guesses")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"tmdbId\":" + tmdbId + "}"), session).andExpect(status().isOk());
	}

	@Test
	void listsTheLastThirtyDaysNewestFirstWithTheStateOfEachGame() throws Exception {
		guess(today, 2);
		guess(today.minusDays(2), 2);
		guess(today.minusDays(2), MYSTERY_ID);

		String body = mockMvc.perform(get("/api/daily/me/games").cookie(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.firstGameDate").value("2020-01-01"))
			.andExpect(jsonPath("$.days.length()").value(30))
			.andExpect(jsonPath("$.days[0].date").value(today.toString()))
			.andExpect(jsonPath("$.days[0].number").value(calendar.gameNumber(today)))
			.andExpect(jsonPath("$.days[0].status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.days[0].attempts").value(1))
			.andExpect(jsonPath("$.days[0].archive").value(false))
			.andExpect(jsonPath("$.days[1].status").doesNotExist())
			.andExpect(jsonPath("$.days[2].status").value("WON"))
			.andExpect(jsonPath("$.days[2].score").value(925))
			.andExpect(jsonPath("$.days[2].archive").value(true))
			.andExpect(jsonPath("$.days[29].date").value(today.minusDays(29).toString()))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).doesNotContain(String.valueOf(MYSTERY_ID), MYSTERY_TITLE);
	}

	@Test
	void periodIsClampedBetweenTheFirstGameAndToday() throws Exception {
		mockMvc.perform(get("/api/daily/me/games").param("from", today.minusDays(1).toString())
			.param("to", today.plusDays(10).toString())
			.cookie(session))
			.andExpect(jsonPath("$.days.length()").value(2))
			.andExpect(jsonPath("$.days[0].date").value(today.toString()));

		mockMvc.perform(get("/api/daily/me/games").param("from", "2019-12-01").param("to", "2020-01-03").cookie(session))
			.andExpect(jsonPath("$.days.length()").value(3))
			.andExpect(jsonPath("$.days[2].date").value("2020-01-01"))
			.andExpect(jsonPath("$.days[2].number").value(1));

		mockMvc.perform(get("/api/daily/me/games").param("to", "2019-06-01").cookie(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.days.length()").value(0));
	}

	@Test
	void refusesTooLongPeriodsInvalidDatesAndAnonymousVisitors() throws Exception {
		mockMvc.perform(get("/api/daily/me/games").param("from", today.minusDays(400).toString()).cookie(session))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/daily/me/games").param("from", "hier").cookie(session))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/daily/me/games")).andExpect(status().isUnauthorized());
	}
}
