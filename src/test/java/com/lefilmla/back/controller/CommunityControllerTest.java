package com.lefilmla.back.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.entity.User;
import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import com.lefilmla.back.repository.UserTitleRepository;
import com.lefilmla.back.support.TestAuth;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CommunityControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestAuth testAuth;

	@Autowired
	private UserTitleRepository repository;

	/** Un titre propre à chaque test : la base est partagée entre les tests. */
	private long tmdbId;

	private User critic;

	private User silent;

	@BeforeEach
	void setUp() {
		tmdbId = ThreadLocalRandom.current().nextLong(1_000_000, 9_000_000);
		critic = testAuth.createUser(Role.USER, AiAccess.NONE);
		silent = testAuth.createUser(Role.USER, AiAccess.NONE);
		User curious = testAuth.createUser(Role.USER, AiAccess.NONE);
		Instant now = Instant.now();
		save(critic, UserTitleStatus.WATCHED, 9, "Un chef-d'œuvre.", now);
		save(silent, UserTitleStatus.WATCHED, 6, null, now.minusSeconds(60));
		save(curious, UserTitleStatus.WANT_TO_WATCH, null, null, now);
	}

	private void save(User user, UserTitleStatus status, Integer halfStars, String review, Instant at) {
		UserTitle entry = new UserTitle(user.getId(), TitleType.MOVIE, tmdbId, at);
		entry.apply(status, halfStars, review, at);
		entry.describe("Film de test", null, null);
		repository.saveAndFlush(entry);
	}

	@Test
	void visitorsSeeAverageAndCountsButNotReviews() throws Exception {
		mockMvc.perform(get("/api/movies/movie/" + tmdbId + "/community"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.watchedCount").value(2))
			.andExpect(jsonPath("$.ratingCount").value(2))
			// (4,5 + 3) / 2 = 3,75 → 3,8
			.andExpect(jsonPath("$.averageRating").value(3.8))
			.andExpect(jsonPath("$.reviewCount").value(1))
			.andExpect(jsonPath("$.reviews").doesNotExist());
	}

	@Test
	void membersSeeReviewsWithAuthorAndTheirOwnFlagged() throws Exception {
		mockMvc.perform(get("/api/movies/movie/" + tmdbId + "/community").cookie(testAuth.sessionCookie(critic)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reviews.length()").value(1))
			.andExpect(jsonPath("$.reviews[0].author").value(critic.getUsername()))
			.andExpect(jsonPath("$.reviews[0].rating").value(4.5))
			.andExpect(jsonPath("$.reviews[0].review").value("Un chef-d'œuvre."))
			.andExpect(jsonPath("$.reviews[0].mine").value(true))
			.andExpect(jsonPath("$.reviews[0].id").isNotEmpty());
		mockMvc.perform(get("/api/movies/movie/" + tmdbId + "/community").cookie(testAuth.sessionCookie(silent)))
			.andExpect(jsonPath("$.reviews[0].mine").value(false));
	}

	@Test
	void titleWithoutActivityHasZeroCountsAndNoAverage() throws Exception {
		mockMvc.perform(get("/api/movies/tv/" + tmdbId + "/community"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.watchedCount").value(0))
			.andExpect(jsonPath("$.ratingCount").value(0))
			.andExpect(jsonPath("$.averageRating").isEmpty())
			.andExpect(jsonPath("$.reviewCount").value(0));
	}
}
