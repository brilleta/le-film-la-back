package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class MovieEligibilityTest {

	private static final Set<Integer> EXCLUDED = Set.of(99);

	private static ObjectNode movie() {
		return (ObjectNode) DailyTestData.eligibleMovie(1);
	}

	@Test
	void movieWithPosterCastAndDirectorIsEligible() {
		assertThat(MovieEligibility.isEligible(movie(), EXCLUDED)).isTrue();
	}

	@Test
	void adultMovieIsRejected() {
		ObjectNode movie = movie();
		movie.put("adult", true);
		assertThat(MovieEligibility.isEligible(movie, EXCLUDED)).isFalse();
	}

	@Test
	void documentaryIsRejected() {
		ObjectNode movie = movie();
		((ArrayNode) movie.get("genres")).addObject().put("id", 99).put("name", "Documentaire");
		assertThat(MovieEligibility.isEligible(movie, EXCLUDED)).isFalse();
	}

	@Test
	void movieWithoutPosterIsRejected() {
		ObjectNode missing = movie();
		missing.remove("poster_path");
		ObjectNode nullPoster = movie();
		nullPoster.putNull("poster_path");
		assertThat(MovieEligibility.isEligible(missing, EXCLUDED)).isFalse();
		assertThat(MovieEligibility.isEligible(nullPoster, EXCLUDED)).isFalse();
	}

	@Test
	void movieWithoutCastIsRejected() {
		ObjectNode movie = movie();
		((ObjectNode) movie.get("credits")).putArray("cast");
		assertThat(MovieEligibility.isEligible(movie, EXCLUDED)).isFalse();
	}

	@Test
	void movieWithoutDirectorIsRejected() {
		ObjectNode movie = movie();
		((ObjectNode) movie.get("credits")).putArray("crew").addObject().put("name", "Comp").put("job", "Original Music Composer");
		assertThat(MovieEligibility.isEligible(movie, EXCLUDED)).isFalse();
	}

	@Test
	void movieWithoutCreditsIsRejected() {
		ObjectNode movie = movie();
		movie.remove("credits");
		assertThat(MovieEligibility.isEligible(movie, EXCLUDED)).isFalse();
	}
}
