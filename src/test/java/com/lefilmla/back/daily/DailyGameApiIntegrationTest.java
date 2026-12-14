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
import com.lefilmla.back.exception.TmdbNotFoundException;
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
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.node.ObjectNode;

/**
 * API du jeu : le film du jour ne fuit dans aucune réponse avant la fin de la partie, les dates futures sont
 * refusées, les archives réservées aux connectés.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DailyGameApiIntegrationTest {

	private static final long MYSTERY_ID = 987_654_321L;

	private static final String MYSTERY_TITLE = "Titre Mystère Introuvable";

	private static final String MYSTERY_POSTER = "/affiche-secrete-mystere.jpg";

	private static final String MYSTERY_ONLY_ACTOR = "Acteur Seulement Mystère";

	private static final long GUESS_ID = 2L;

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

	@BeforeEach
	void setUp() {
		today = calendar.today();
		movies.deleteAll();
		movies.insertIfAbsent(today, MYSTERY_ID, "AUTO", Instant.now(), null);
		ObjectNode mystery = ComparisonTestData.movie(MYSTERY_ID);
		mystery.put("title", MYSTERY_TITLE);
		mystery.put("poster_path", MYSTERY_POSTER);
		((ObjectNode) mystery.get("credits")).set("cast", DailyTestData.JSON.readTree(
				"[{\"id\":100,\"name\":\"Acteur A\"},{\"id\":555,\"name\":\"" + MYSTERY_ONLY_ACTOR + "\"}]"));
		when(tmdbClient.movieWithCredits(anyLong()))
			.thenAnswer(invocation -> ComparisonTestData.movie(invocation.getArgument(0)));
		when(tmdbClient.movieWithCredits(MYSTERY_ID)).thenReturn(mystery);
	}

	private ResultActions guess(String date, String body, Cookie... cookies) throws Exception {
		return TestAuth.performWithCsrf(mockMvc,
				post("/api/daily/" + date + "/guesses").contentType(MediaType.APPLICATION_JSON).content(body), cookies);
	}

	private static void assertNoLeak(String body) {
		assertThat(body).doesNotContain(String.valueOf(MYSTERY_ID), MYSTERY_TITLE, MYSTERY_POSTER, MYSTERY_ONLY_ACTOR);
	}

	@Test
	void todayGivesTheNumberAndTheParisDateWithoutTheMovie() throws Exception {
		String body = mockMvc.perform(get("/api/daily/today"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.date").value(today.toString()))
			.andExpect(jsonPath("$.number").value(calendar.gameNumber(today)))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertNoLeak(body);
	}

	@Test
	void wrongGuessComparesWithoutRevealingTheMovie() throws Exception {
		String body = guess("today", "{\"tmdbId\":2,\"previousGuesses\":[3,4]}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.guess.movie.tmdbId").value(GUESS_ID))
			.andExpect(jsonPath("$.guess.found").value(false))
			.andExpect(jsonPath("$.guess.criteria.length()").value(13))
			.andExpect(jsonPath("$.guess.criteria[3].key").value("CAST"))
			.andExpect(jsonPath("$.guess.criteria[3].status").value("PARTIAL"))
			.andExpect(jsonPath("$.guess.criteria[3].items.length()").value(1))
			.andExpect(jsonPath("$.guess.criteria[3].items[0].label").value("Acteur A"))
			.andExpect(jsonPath("$.attempts").value(3))
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.score").doesNotExist())
			.andExpect(jsonPath("$.movie").doesNotExist())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertNoLeak(body);
	}

	@Test
	void findingTheMovieRevealsItWithTheScore() throws Exception {
		guess(today.toString(), "{\"tmdbId\":" + MYSTERY_ID + ",\"previousGuesses\":[2,3]}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.guess.found").value(true))
			.andExpect(jsonPath("$.status").value("WON"))
			.andExpect(jsonPath("$.attempts").value(3))
			.andExpect(jsonPath("$.score").value(850))
			.andExpect(jsonPath("$.movie.tmdbId").value(MYSTERY_ID))
			.andExpect(jsonPath("$.movie.title").value(MYSTERY_TITLE))
			.andExpect(jsonPath("$.movie.posterPath").value(MYSTERY_POSTER));
	}

	@Test
	void givingUpRevealsTheMovie() throws Exception {
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/give-up"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("GAVE_UP"))
			.andExpect(jsonPath("$.score").value(0))
			.andExpect(jsonPath("$.movie.title").value(MYSTERY_TITLE));
	}

	@Test
	void sameMovieCannotBeGuessedTwice() throws Exception {
		guess("today", "{\"tmdbId\":2,\"previousGuesses\":[2]}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.error").value("ALREADY_GUESSED"));
	}

	@Test
	void noGuessOnceTheMovieWasFound() throws Exception {
		guess("today", "{\"tmdbId\":2,\"previousGuesses\":[" + MYSTERY_ID + "]}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.error").value("GAME_FINISHED"));
	}

	@Test
	void unknownMovieIsNotFound() throws Exception {
		when(tmdbClient.movieWithCredits(42L)).thenThrow(new TmdbNotFoundException());
		guess("today", "{\"tmdbId\":42}").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error").value("NOT_FOUND"));
	}

	@Test
	void invalidGuessIsRejected() throws Exception {
		guess("today", "{}").andExpect(status().isBadRequest());
		guess("today", "{\"tmdbId\":-1}").andExpect(status().isBadRequest());
		guess("today", "{\"tmdbId\":2,\"previousGuesses\":[null]}").andExpect(status().isBadRequest());
	}

	@Test
	void futureDatesAreNotFoundForEveryone() throws Exception {
		Cookie session = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		String tomorrow = today.plusDays(1).toString();
		movies.insertIfAbsent(today.plusDays(1), MYSTERY_ID, "AUTO", Instant.now(), null);

		mockMvc.perform(get("/api/daily/" + tomorrow).cookie(session)).andExpect(status().isNotFound());
		guess(tomorrow, "{\"tmdbId\":2}", session).andExpect(status().isNotFound());
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/" + tomorrow + "/give-up"), session)
			.andExpect(status().isNotFound());
		// un anonyme n'apprend même pas que la date est future
		mockMvc.perform(get("/api/daily/" + tomorrow)).andExpect(status().isUnauthorized());
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/" + tomorrow + "/give-up"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void pastDatesNeedAnAccount() throws Exception {
		LocalDate yesterday = today.minusDays(1);
		movies.insertIfAbsent(yesterday, 2, "AUTO", Instant.now(), null);
		Cookie session = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));

		mockMvc.perform(get("/api/daily/" + yesterday)).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
		guess(yesterday.toString(), "{\"tmdbId\":3}").andExpect(status().isUnauthorized());
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/" + yesterday + "/give-up"))
			.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/daily/" + yesterday).cookie(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.number").value(calendar.gameNumber(yesterday)));
		guess(yesterday.toString(), "{\"tmdbId\":2}", session).andExpect(status().isOk())
			.andExpect(jsonPath("$.guess.found").value(true));
	}

	@Test
	void datesBeforeTheFirstGameOrInvalidAreRejected() throws Exception {
		Cookie session = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		mockMvc.perform(get("/api/daily/2019-12-31").cookie(session)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/daily/hier").cookie(session)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("INVALID_REQUEST"));
	}

	@Test
	void personalRoutesNeedAnAccount() throws Exception {
		mockMvc.perform(get("/api/daily/me/stats")).andExpect(status().isUnauthorized());
	}

	@Test
	void searchReturnsMoviesByPopularityWithYearAndPoster() throws Exception {
		when(tmdbClient.searchMovies("matrix")).thenReturn(DailyTestData.JSON.readTree("""
				{"results":[
				  {"id":604,"title":"Matrix Reloaded","release_date":"2003-05-15","poster_path":"/r.jpg","popularity":20.5},
				  {"id":603,"title":"Matrix","release_date":"1999-03-31","poster_path":"/m.jpg","popularity":80.1},
				  {"id":999,"title":"Matrix inconnu","release_date":"","poster_path":null,"popularity":0.1}]}
				"""));

		mockMvc.perform(get("/api/daily/search").param("q", "  matrix "))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(3))
			.andExpect(jsonPath("$[0].tmdbId").value(603))
			.andExpect(jsonPath("$[0].year").value(1999))
			.andExpect(jsonPath("$[0].posterPath").value("/m.jpg"))
			.andExpect(jsonPath("$[1].tmdbId").value(604))
			.andExpect(jsonPath("$[2].year").doesNotExist());
		mockMvc.perform(get("/api/daily/search").param("q", " ")).andExpect(jsonPath("$.length()").value(0));
		mockMvc.perform(get("/api/daily/search").param("q", "x".repeat(101))).andExpect(status().isBadRequest());
	}

	@Test
	void guessesAreRateLimited() throws Exception {
		int capacity = 30;
		for (int i = 0; i < capacity; i++) {
			TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/give-up").with(request -> {
				request.setRemoteAddr("10.9.8.7");
				return request;
			})).andExpect(status().isOk());
		}
		TestAuth.performWithCsrf(mockMvc, post("/api/daily/today/give-up").with(request -> {
			request.setRemoteAddr("10.9.8.7");
			return request;
		})).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.error").value("RATE_LIMITED"));
	}
}
