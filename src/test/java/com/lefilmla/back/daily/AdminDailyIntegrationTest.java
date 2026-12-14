package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

/** Programme du film du jour côté admin : consultation, film imposé, retour au tirage, dates figées. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminDailyIntegrationTest {

	private static final long CANDIDATE_ID = 4242L;

	private static final long INELIGIBLE_ID = 666L;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	TestAuth testAuth;

	@Autowired
	DailyMovieRepository movies;

	@Autowired
	DailyCandidateRepository candidates;

	@Autowired
	DailyCalendar calendar;

	@MockitoBean
	TmdbClient tmdbClient;

	private LocalDate today;

	private User admin;

	private Cookie adminSession;

	@BeforeEach
	void setUp() {
		today = calendar.today();
		movies.deleteAll();
		candidates.deleteAll();
		candidates.save(new DailyCandidate(CANDIDATE_ID, CandidateCategory.CLASSIC, Instant.now()));
		movies.insertIfAbsent(today, 11, "AUTO", Instant.now(), null);
		movies.insertIfAbsent(today.plusDays(1), 12, "AUTO", Instant.now(), null);
		when(tmdbClient.movieWithCredits(anyLong()))
			.thenAnswer(invocation -> ComparisonTestData.movie(invocation.getArgument(0)));
		ObjectNode ineligible = ComparisonTestData.movie(INELIGIBLE_ID);
		ineligible.put("poster_path", "");
		when(tmdbClient.movieWithCredits(INELIGIBLE_ID)).thenReturn(ineligible);
		admin = testAuth.createUser(Role.ADMIN, AiAccess.GRANTED);
		adminSession = testAuth.sessionCookie(admin);
	}

	private ResultActions force(LocalDate date, long tmdbId, Cookie session) throws Exception {
		return TestAuth.performWithCsrf(mockMvc, put("/api/admin/daily/" + date)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"tmdbId\":" + tmdbId + "}"), session);
	}

	@Test
	void overviewListsTheNextAndLastThirtyDays() throws Exception {
		mockMvc.perform(get("/api/admin/daily").cookie(adminSession))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.today").value(today.toString()))
			.andExpect(jsonPath("$.upcoming.length()").value(30))
			.andExpect(jsonPath("$.upcoming[0].date").value(today.plusDays(1).toString()))
			.andExpect(jsonPath("$.upcoming[0].movie.title").value("Film 12"))
			.andExpect(jsonPath("$.upcoming[0].source").value("AUTO"))
			.andExpect(jsonPath("$.upcoming[0].stats").doesNotExist())
			.andExpect(jsonPath("$.upcoming[29].movie").doesNotExist())
			.andExpect(jsonPath("$.past.length()").value(30))
			.andExpect(jsonPath("$.past[0].date").value(today.toString()))
			.andExpect(jsonPath("$.past[0].movie.title").value("Film 11"))
			.andExpect(jsonPath("$.past[0].stats.played").isNumber());
	}

	@Test
	void adminForcesAMovieOnAFutureDate() throws Exception {
		force(today.plusDays(1), 77, adminSession).andExpect(status().isOk())
			.andExpect(jsonPath("$.movie.tmdbId").value(77))
			.andExpect(jsonPath("$.source").value("ADMIN"));
		force(today.plusDays(20), 78, adminSession).andExpect(status().isOk());

		DailyMovie forced = movies.findById(today.plusDays(1)).orElseThrow();
		assertThat(forced.getTmdbId()).isEqualTo(77);
		assertThat(forced.getSource()).isEqualTo(DailyMovieSource.ADMIN);
		assertThat(forced.getCreatedBy()).isEqualTo(admin.getId());
		assertThat(movies.findById(today.plusDays(20)).orElseThrow().getTmdbId()).isEqualTo(78);
	}

	@Test
	void todayAndPastDaysAreLocked() throws Exception {
		force(today, 77, adminSession).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error").value("DATE_LOCKED"));
		force(today.minusDays(3), 77, adminSession).andExpect(status().isConflict());
		TestAuth.performWithCsrf(mockMvc, delete("/api/admin/daily/" + today), adminSession)
			.andExpect(status().isConflict());
		assertThat(movies.findById(today).orElseThrow().getTmdbId()).isEqualTo(11);
	}

	@Test
	void unplayableMovieIsRefused() throws Exception {
		force(today.plusDays(2), INELIGIBLE_ID, adminSession).andExpect(status().isBadRequest());
		assertThat(movies.findById(today.plusDays(2))).isEmpty();
	}

	@Test
	void resetGoesBackToAnAutomaticDraw() throws Exception {
		force(today.plusDays(1), 77, adminSession);

		TestAuth.performWithCsrf(mockMvc, delete("/api/admin/daily/" + today.plusDays(1)), adminSession)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.source").value("AUTO"))
			.andExpect(jsonPath("$.movie.tmdbId").value(CANDIDATE_ID));

		assertThat(movies.findById(today.plusDays(1)).orElseThrow().getSource()).isEqualTo(DailyMovieSource.AUTO);
	}

	@Test
	void onlyAdminsManageTheProgramme() throws Exception {
		Cookie user = testAuth.sessionCookie(testAuth.createUser(Role.USER, AiAccess.NONE));
		mockMvc.perform(get("/api/admin/daily").cookie(user)).andExpect(status().isForbidden());
		force(today.plusDays(1), 77, user).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/daily")).andExpect(status().isUnauthorized());
		assertThat(movies.findById(today.plusDays(1)).orElseThrow().getTmdbId()).isEqualTo(12);
	}
}
