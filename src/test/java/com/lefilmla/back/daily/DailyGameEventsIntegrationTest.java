package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.config.KafkaTopics;
import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.events.daily.DailyGameFinishedEvent;
import com.lefilmla.back.events.outbox.OutboxEvent;
import com.lefilmla.back.events.outbox.OutboxEventRepository;
import com.lefilmla.back.support.TestAuth;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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

/** De la fin de partie aux statistiques du jour : outbox, Kafka, consommateur ; archives et rattachements exclus. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DailyGameEventsIntegrationTest {

	private static final long MYSTERY_ID = 987_654_321L;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	TestAuth testAuth;

	@Autowired
	DailyMovieRepository movies;

	@Autowired
	DailyCalendar calendar;

	@Autowired
	OutboxEventRepository outbox;

	@Autowired
	DailyGlobalStatsService globalStats;

	@Autowired
	JsonMapper jsonMapper;

	@MockitoBean
	TmdbClient tmdbClient;

	private LocalDate today;

	private Instant start;

	@BeforeEach
	void setUp() {
		today = calendar.today();
		start = Instant.now();
		movies.deleteAll();
		movies.insertIfAbsent(today, MYSTERY_ID, "AUTO", Instant.now(), null);
		movies.insertIfAbsent(today.minusDays(1), MYSTERY_ID, "AUTO", Instant.now(), null);
		when(tmdbClient.movieWithCredits(anyLong()))
			.thenAnswer(invocation -> ComparisonTestData.movie(invocation.getArgument(0)));
	}

	private ResultActions guess(String date, long tmdbId, String previous, Cookie... session) throws Exception {
		return TestAuth.performWithCsrf(mockMvc, post("/api/daily/" + date + "/guesses")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"tmdbId\":" + tmdbId + ",\"previousGuesses\":" + previous + "}"), session);
	}

	private List<DailyGameFinishedEvent> publishedSinceStart() {
		return outbox.findAll()
			.stream()
			.filter(event -> event.getTopic().equals(KafkaTopics.DAILY_GAME_EVENTS))
			.filter(event -> !event.getCreatedAt().isBefore(start))
			.map(OutboxEvent::getPayload)
			.map(payload -> jsonMapper.readValue(payload, DailyGameFinishedEvent.class))
			.toList();
	}

	@Test
	void finishedGamesOfTheDayAreCountedButNotArchivesNorImports() throws Exception {
		DailyGlobalStats before = globalStats.stats(today);

		// anonyme : trouvé au 3e essai
		guess("today", MYSTERY_ID, "[2,3]").andExpect(jsonPath("$.status").value("WON"));
		// anonyme : abandon après 4 essais
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/give-up").param("attempts", "4"));
		// connecté : abandon après 1 essai
		Cookie quitter = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		guess("today", 2, "[]", quitter);
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/give-up"), quitter).andExpect(status().isOk());
		// connecté : archive gagnée, jamais comptée
		Cookie archivist = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		guess(today.minusDays(1).toString(), MYSTERY_ID, "[]", archivist).andExpect(jsonPath("$.status").value("WON"));
		// connecté : rattachement d'une partie anonyme déjà comptée à sa fin
		Cookie importer = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/import").contentType(MediaType.APPLICATION_JSON)
			.content("{\"guesses\":[2," + MYSTERY_ID + "],\"gaveUp\":false}"), importer)
			.andExpect(jsonPath("$.status").value("WON"));

		List<DailyGameFinishedEvent> events = publishedSinceStart();
		assertThat(events).extracting(DailyGameFinishedEvent::found, DailyGameFinishedEvent::attempts,
				DailyGameFinishedEvent::loggedIn)
			.containsExactlyInAnyOrder(tuple(true, 3, false),
					tuple(false, 4, false),
					tuple(false, 1, true));
		assertThat(events).allMatch(event -> event.gameDate().equals(today));
		assertThat(outbox.findAll().stream().filter(event -> !event.getCreatedAt().isBefore(start))
			.filter(event -> event.getTopic().equals(KafkaTopics.DAILY_GAME_EVENTS))
			.map(OutboxEvent::getPayload)).noneMatch(payload -> payload.contains(String.valueOf(MYSTERY_ID)));

		await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
			DailyGlobalStats after = globalStats.stats(today);
			assertThat(after.played()).isGreaterThanOrEqualTo(before.played() + 3);
			assertThat(after.won()).isGreaterThanOrEqualTo(before.won() + 1);
			assertThat(after.distribution().getOrDefault(3, 0))
				.isGreaterThanOrEqualTo(before.distribution().getOrDefault(3, 0) + 1);
		});
	}

	@Test
	void playerSeesTheDayStatsOnlyOnceTheirGameIsFinished() throws Exception {
		Cookie player = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		mockMvc.perform(get("/api/daily/today/stats").cookie(player))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error").value("GAME_NOT_FINISHED"));
		guess("today", 2, "[]", player);
		mockMvc.perform(get("/api/daily/today/stats").cookie(player)).andExpect(status().isForbidden());

		guess("today", MYSTERY_ID, "[]", player);

		mockMvc.perform(get("/api/daily/today/stats").cookie(player))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.date").value(today.toString()))
			.andExpect(jsonPath("$.played").isNumber());
	}

	@Test
	void anonymousVisitorReadsTodaysStatsButNotOtherDays() throws Exception {
		mockMvc.perform(get("/api/daily/today/stats")).andExpect(status().isOk());
		mockMvc.perform(get("/api/daily/" + today.minusDays(1) + "/stats")).andExpect(status().isUnauthorized());
	}
}
