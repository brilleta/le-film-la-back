package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.entity.User;
import com.lefilmla.back.support.TestAuth;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.node.ObjectNode;

/** Parties des joueurs connectés : enregistrées, reprises, protégées contre les doublons et la concurrence. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DailyPlayerGameIntegrationTest {

	private static final long MYSTERY_ID = 987_654_321L;

	private static final String MYSTERY_TITLE = "Titre Mystère Introuvable";

	@Autowired
	MockMvc mockMvc;

	@Autowired
	TestAuth testAuth;

	@Autowired
	DailyMovieRepository movies;

	@Autowired
	DailyGameRepository games;

	@Autowired
	DailyCalendar calendar;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	TmdbClient tmdbClient;

	@MockitoBean
	HintImages hintImages;

	private LocalDate today;

	private User user;

	private Cookie session;

	@BeforeEach
	void setUp() {
		today = calendar.today();
		movies.deleteAll();
		movies.insertIfAbsent(today, MYSTERY_ID, "AUTO", Instant.now(), null);
		movies.insertIfAbsent(today.minusDays(1), 2, "AUTO", Instant.now(), null);
		ObjectNode mystery = ComparisonTestData.movie(MYSTERY_ID);
		mystery.put("title", MYSTERY_TITLE);
		mystery.put("tagline", "Un slogan");
		when(tmdbClient.movieWithCredits(anyLong()))
			.thenAnswer(invocation -> ComparisonTestData.movie(invocation.getArgument(0)));
		when(tmdbClient.movieWithCredits(MYSTERY_ID)).thenReturn(mystery);
		when(hintImages.shrunk(anyString(), anyInt())).thenReturn(new byte[] { 1 });
		user = testAuth.createUser(Role.USER, AiAccess.NONE);
		session = testAuth.sessionCookie(user);
	}

	private ResultActions guess(String date, long tmdbId) throws Exception {
		return TestAuth.performWithCsrf(mockMvc, post("/api/daily/" + date + "/guesses")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"tmdbId\":" + tmdbId + "}"), session);
	}

	private ResultActions importGame(String date, String body, Cookie... cookies) throws Exception {
		return TestAuth.performWithCsrf(mockMvc,
				post("/api/daily/" + date + "/import").contentType(MediaType.APPLICATION_JSON).content(body), cookies);
	}

	@Test
	void guessesAreSavedAndResumedFromAnyDevice() throws Exception {
		guess("today", 2).andExpect(status().isOk()).andExpect(jsonPath("$.attempts").value(1));
		// l'état envoyé par le client est ignoré : le back compte lui-même
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/guesses").contentType(MediaType.APPLICATION_JSON)
			.content("{\"tmdbId\":3,\"previousGuesses\":[10,11,12,13,14,15,16,17]}"), session)
			.andExpect(jsonPath("$.attempts").value(2))
			.andExpect(jsonPath("$.hints.jokers[0].unlocked").value(false));

		String body = mockMvc.perform(get("/api/daily/today").cookie(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.game.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.game.attempts").value(2))
			.andExpect(jsonPath("$.game.guesses.length()").value(2))
			.andExpect(jsonPath("$.game.guesses[0].movie.tmdbId").value(3))
			.andExpect(jsonPath("$.game.guesses[0].criteria.length()").value(13))
			.andExpect(jsonPath("$.game.guesses[1].movie.tmdbId").value(2))
			.andExpect(jsonPath("$.game.score").doesNotExist())
			.andExpect(jsonPath("$.game.movie").doesNotExist())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).doesNotContain(String.valueOf(MYSTERY_ID), MYSTERY_TITLE);
	}

	@Test
	void anonymousVisitorHasNoSavedGame() throws Exception {
		guess("today", 2);
		mockMvc.perform(get("/api/daily/today")).andExpect(jsonPath("$.game").doesNotExist());
	}

	@Test
	void sameMovieIsRefusedFromTheSavedGame() throws Exception {
		guess("today", 2).andExpect(status().isOk());
		guess("today", 2).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("ALREADY_GUESSED"));
	}

	private ResultActions useJoker(String joker, Cookie cookie) throws Exception {
		return TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/jokers")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"joker\":\"" + joker + "\",\"attempts\":50,\"jokers\":[]}"), cookie);
	}

	@Test
	void jokersFollowTheSavedGameNotTheClient() throws Exception {
		mockMvc.perform(get("/api/daily/today").param("attempts", "12").param("jokers", "TAGLINE").cookie(session))
			.andExpect(jsonPath("$.hints.jokers[0].unlocked").value(false))
			.andExpect(jsonPath("$.hints.tagline").doesNotExist());
		useJoker("TITLE", session).andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("HINT_LOCKED"));
		mockMvc.perform(get("/api/daily/today/hints/images/POSTER_BLURRED").param("attempts", "50").cookie(session))
			.andExpect(status().isForbidden());

		for (long id = 2; id < 10; id++) {
			guess("today", id).andExpect(status().isOk());
		}
		// palier atteint, mais l'image n'est servie qu'une fois le joker pris
		mockMvc.perform(get("/api/daily/today/hints/images/POSTER_BLURRED").cookie(session))
			.andExpect(status().isForbidden());

		useJoker("TAGLINE", session).andExpect(status().isOk())
			.andExpect(jsonPath("$.tagline").value("Un slogan"))
			.andExpect(jsonPath("$.penalty").value(75));
		useJoker("TAGLINE", session).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error").value("JOKER_USED"));
		useJoker("POSTER_BLURRED", session).andExpect(status().isOk());
		mockMvc.perform(get("/api/daily/today/hints/images/POSTER_BLURRED").cookie(session))
			.andExpect(status().isOk());
		mockMvc.perform(get("/api/daily/today").cookie(session))
			.andExpect(jsonPath("$.hints.tagline").value("Un slogan"))
			.andExpect(jsonPath("$.hints.penalty").value(200))
			.andExpect(jsonPath("$.hints.jokers[5].used").value(true));

		guess("today", MYSTERY_ID).andExpect(jsonPath("$.status").value("WON"))
			.andExpect(jsonPath("$.score").value(1000 - 8 * 75 - 200));
		useJoker("TITLE", session).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error").value("GAME_FINISHED"));
	}

	@Test
	void loggedInPlayerSendsOnlyTheJoker() throws Exception {
		for (long id = 2; id < 5; id++) {
			guess("today", id);
		}
		// le front n'envoie que le joker pour un connecté : sa partie en base fait foi
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/jokers")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"joker\":\"TITLE\"}"), session)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.penalty").value(100));
	}

	@Test
	void hintsUnlockedForFreeBeforeJokersCostNothing() throws Exception {
		for (long id = 2; id < 7; id++) {
			guess("today", id);
		}
		// ce que fait la migration V10 pour une partie en cours à 5 essais
		jdbc.update("update daily_game set jokers = '[{\"joker\":\"TAGLINE\",\"cost\":0}]'::jsonb where user_id = ?",
				user.getId());

		mockMvc.perform(get("/api/daily/today").cookie(session))
			.andExpect(jsonPath("$.hints.tagline").value("Un slogan"))
			.andExpect(jsonPath("$.hints.penalty").value(0));
		guess("today", MYSTERY_ID).andExpect(jsonPath("$.score").value(1000 - 5 * 75));
	}

	@Test
	void winningIsSavedAndEndsTheGame() throws Exception {
		guess("today", 2);
		guess("today", MYSTERY_ID).andExpect(jsonPath("$.status").value("WON"))
			.andExpect(jsonPath("$.score").value(925))
			.andExpect(jsonPath("$.movie.title").value(MYSTERY_TITLE));

		guess("today", 3).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("GAME_FINISHED"));
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/give-up"), session)
			.andExpect(status().isConflict());
		mockMvc.perform(get("/api/daily/today").cookie(session))
			.andExpect(jsonPath("$.game.status").value("WON"))
			.andExpect(jsonPath("$.game.score").value(925))
			.andExpect(jsonPath("$.game.movie.tmdbId").value(MYSTERY_ID));
	}

	@Test
	void givingUpIsSaved() throws Exception {
		guess("today", 2);
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/give-up"), session)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.movie.title").value(MYSTERY_TITLE));

		guess("today", 3).andExpect(status().isConflict());
		mockMvc.perform(get("/api/daily/today").cookie(session))
			.andExpect(jsonPath("$.game.status").value("GAVE_UP"))
			.andExpect(jsonPath("$.game.score").value(0))
			.andExpect(jsonPath("$.game.attempts").value(1));
	}

	@Test
	void simultaneousGuessesAreAllKept() throws Exception {
		int threads = 6;
		CyclicBarrier start = new CyclicBarrier(threads);
		List<Callable<Integer>> calls = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			long tmdbId = 100 + i;
			calls.add(() -> {
				start.await();
				return guess("today", tmdbId).andReturn().getResponse().getStatus();
			});
		}
		try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
			for (Future<Integer> result : executor.invokeAll(calls)) {
				assertThat(result.get()).isEqualTo(200);
			}
		}

		DailyGame game = games.findByUserIdAndGameDate(user.getId(), today).orElseThrow();
		assertThat(game.getAttempts()).isEqualTo(threads);
		assertThat(games.count()).isPositive();
		mockMvc.perform(get("/api/daily/today").cookie(session))
			.andExpect(jsonPath("$.game.guesses.length()").value(threads));
	}

	@Test
	void anonymousGameIsImportedAndRecomputedUpToTheWinningGuess() throws Exception {
		importGame("today", "{\"guesses\":[2,3,2," + MYSTERY_ID + ",4],\"gaveUp\":false}", session)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WON"))
			.andExpect(jsonPath("$.attempts").value(3))
			.andExpect(jsonPath("$.score").value(850))
			.andExpect(jsonPath("$.guesses[0].movie.tmdbId").value(MYSTERY_ID))
			.andExpect(jsonPath("$.guesses[0].found").value(true))
			.andExpect(jsonPath("$.movie.title").value(MYSTERY_TITLE));

		importGame("today", "{\"guesses\":[5],\"gaveUp\":false}", session).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error").value("GAME_EXISTS"));
	}

	@Test
	void importedGameKeepsOnlyTheJokersItsGuessesUnlocked() throws Exception {
		importGame("today", "{\"guesses\":[2,3," + MYSTERY_ID + "],\"gaveUp\":false,\"jokers\":[\"TITLE\",\"FACE\",\"TAGLINE\"]}",
				session)
			.andExpect(jsonPath("$.status").value("WON"))
			.andExpect(jsonPath("$.score").value(1000 - 2 * 75 - 100));
	}

	@Test
	void importedGameCanBeAbandonedOrInProgress() throws Exception {
		importGame("today", "{\"guesses\":[2,3],\"gaveUp\":true}", session)
			.andExpect(jsonPath("$.status").value("GAVE_UP"))
			.andExpect(jsonPath("$.score").value(0));

		Cookie other = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		importGame("today", "{\"guesses\":[2,3],\"gaveUp\":false}", other)
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.movie").doesNotExist());
	}

	@Test
	void importIsRefusedWhenAGameExistsForAnotherDayOrWithoutAccount() throws Exception {
		guess("today", 2);
		importGame("today", "{\"guesses\":[3],\"gaveUp\":false}", session).andExpect(status().isConflict());
		importGame(today.minusDays(1).toString(), "{\"guesses\":[3],\"gaveUp\":false}", session)
			.andExpect(status().isBadRequest());
		importGame("today", "{\"guesses\":[3],\"gaveUp\":false}").andExpect(status().isUnauthorized());
		importGame("today", "{\"guesses\":[],\"gaveUp\":false}", session).andExpect(status().isBadRequest());
	}

	@Test
	void personalStatsCountTodaysGamesButNotArchives() throws Exception {
		// archive : la partie d'hier, jouée aujourd'hui
		guess(today.minusDays(1).toString(), 2).andExpect(jsonPath("$.status").value("WON"));
		guess("today", 2);
		guess("today", MYSTERY_ID);

		assertThat(games.findByUserIdAndGameDate(user.getId(), today.minusDays(1)).orElseThrow().isArchive()).isTrue();
		mockMvc.perform(get("/api/daily/me/stats").cookie(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.played").value(1))
			.andExpect(jsonPath("$.won").value(1))
			.andExpect(jsonPath("$.winRate").value(1.0))
			.andExpect(jsonPath("$.currentStreak").value(1))
			.andExpect(jsonPath("$.bestStreak").value(1))
			.andExpect(jsonPath("$.distribution['2']").value(1));
	}
}
