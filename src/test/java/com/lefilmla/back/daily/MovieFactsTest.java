package com.lefilmla.back.daily;

import static com.lefilmla.back.daily.ComparisonTestData.movie;
import static org.assertj.core.api.Assertions.assertThat;

import com.lefilmla.back.daily.MovieFacts.Named;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class MovieFactsTest {

	@Test
	void extractsEveryComparedField() {
		MovieFacts facts = ComparisonTestData.facts(movie(1));

		assertThat(facts.year()).isEqualTo(2000);
		assertThat(facts.genres()).extracting(Named::label).containsExactly("Action", "Science-Fiction");
		assertThat(facts.directors()).containsExactly(new Named("200", "Réal A"));
		assertThat(facts.composers()).containsExactly(new Named("300", "Comp A"));
		assertThat(facts.writers()).containsExactly(new Named("400", "Scén A"));
		assertThat(facts.countries()).containsExactly(new Named("US", "US"));
		assertThat(facts.language()).isEqualTo("en");
		assertThat(facts.runtime()).isEqualTo(120);
		assertThat(facts.rating()).isEqualTo(7.5);
		assertThat(facts.revenue()).isEqualTo(100_000_000L);
		assertThat(facts.studios()).containsExactly(new Named("1", "Warner"));
		assertThat(facts.collection()).isEqualTo(new Named("10", "Saga"));
	}

	@Test
	void zeroesAndEmptyValuesFromTmdbMeanUnknown() {
		ObjectNode movie = movie(1);
		movie.put("release_date", "");
		movie.put("runtime", 0);
		movie.put("revenue", 0);
		movie.put("vote_count", 0);
		movie.putNull("belongs_to_collection");
		movie.put("original_language", "");

		MovieFacts facts = ComparisonTestData.facts(movie);

		assertThat(facts.year()).isNull();
		assertThat(facts.runtime()).isNull();
		assertThat(facts.revenue()).isNull();
		assertThat(facts.rating()).isNull();
		assertThat(facts.collection()).isNull();
		assertThat(facts.language()).isNull();
	}

	@Test
	void missingCreditsGiveEmptyLists() {
		ObjectNode movie = movie(1);
		movie.remove("credits");

		MovieFacts facts = ComparisonTestData.facts(movie);

		assertThat(facts.cast()).isEmpty();
		assertThat(facts.directors()).isEmpty();
		assertThat(facts.writers()).isEmpty();
		assertThat(facts.composers()).isEmpty();
	}

	@Test
	void castIsLimitedToTheTopBilledActors() {
		ObjectNode movie = movie(1);
		ArrayNode cast = ((ObjectNode) movie.get("credits")).putArray("cast");
		for (int i = 0; i < 15; i++) {
			cast.addObject().put("id", 1000 + i).put("name", "Acteur " + i);
		}

		assertThat(ComparisonTestData.facts(movie).cast()).hasSize(10)
			.first()
			.isEqualTo(new Named("1000", "Acteur 0"));
	}

	@Test
	void peopleKeepTheirTmdbPhoto() {
		ObjectNode movie = movie(1);
		((ArrayNode) movie.get("credits").get("cast")).addObject()
			.put("id", 102)
			.put("name", "Acteur C")
			.put("profile_path", "/c.jpg");
		((ObjectNode) movie.get("credits").get("crew").get(0)).put("profile_path", "/real.jpg");

		MovieFacts facts = ComparisonTestData.facts(movie);

		assertThat(facts.cast()).extracting(Named::image).containsExactly(null, null, "/c.jpg");
		assertThat(facts.directors()).containsExactly(new Named("200", "Réal A", "/real.jpg"));
	}

	@Test
	void writerWithSeveralJobsAppearsOnce() {
		ObjectNode movie = movie(1);
		((ArrayNode) movie.get("credits").get("crew")).addObject()
			.put("id", 400)
			.put("name", "Scén A")
			.put("job", "Story")
			.put("department", "Writing");

		assertThat(ComparisonTestData.facts(movie).writers()).hasSize(1);
	}
}
