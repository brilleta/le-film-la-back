package com.lefilmla.back.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.lefilmla.back.config.TmdbProperties;
import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.exception.TmdbNotFoundException;
import com.lefilmla.back.exception.UpstreamException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TmdbClientTest {

	private MockRestServiceServer server;

	private TmdbClient client;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder()
			.baseUrl("https://tmdb.test/3")
			.defaultHeader("Authorization", "Bearer secret");
		server = MockRestServiceServer.bindTo(builder).build();
		TmdbProperties properties = new TmdbProperties("https://tmdb.test/3", "secret", "fr-FR", Duration.ofSeconds(1),
				Duration.ofSeconds(1));
		client = new TmdbClient(builder.build(), properties);
	}

	@Test
	void searchEncodesQueryAndSendsLanguageAndToken() {
		server.expect(requestTo("https://tmdb.test/3/search/multi?language=fr-FR&query=l%27%C3%A9t%C3%A9%20%26%20co"))
			.andExpect(header("Authorization", "Bearer secret"))
			.andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));

		assertThat(client.searchMulti("l'été & co").path("results")).isEmpty();
		server.verify();
	}

	@Test
	void detailsAppendsCreditsVideosWatchProvidersAndRecommendations() {
		server.expect(requestTo("https://tmdb.test/3/tv/42?language=fr-FR&append_to_response=credits,videos,watch/providers,recommendations"))
			.andRespond(withSuccess("{\"id\":42}", MediaType.APPLICATION_JSON));

		assertThat(client.details(TitleType.TV, 42).path("id").asInt()).isEqualTo(42);
		server.verify();
	}

	@Test
	void searchMoviesExcludesAdultMoviesAndEncodesQuery() {
		server.expect(requestTo("https://tmdb.test/3/search/movie?language=fr-FR&include_adult=false&query=am%C3%A9lie%20%26%20co"))
			.andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));

		assertThat(client.searchMovies("amélie & co").path("results")).isEmpty();
		server.verify();
	}

	@Test
	void movieWithCreditsAppendsCreditsAndKeywords() {
		server.expect(requestTo("https://tmdb.test/3/movie/603?language=fr-FR&append_to_response=credits,keywords"))
			.andRespond(withSuccess("{\"id\":603}", MediaType.APPLICATION_JSON));

		assertThat(client.movieWithCredits(603).path("id").asInt()).isEqualTo(603);
		server.verify();
	}

	@Test
	void discoverMoviesSendsPageAndFiltersInOrder() {
		server.expect(requestTo(
				"https://tmdb.test/3/discover/movie?language=fr-FR&page=2&without_genres=99%7C10770&vote_count.gte=5000"))
			.andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));

		Map<String, String> filters = new LinkedHashMap<>();
		filters.put("without_genres", "99|10770");
		filters.put("vote_count.gte", "5000");
		assertThat(client.discoverMovies(filters, 2).path("results")).isEmpty();
		server.verify();
	}

	@Test
	void personAppendsCombinedCredits() {
		server.expect(requestTo("https://tmdb.test/3/person/31?language=fr-FR&append_to_response=combined_credits"))
			.andRespond(withSuccess("{\"id\":31}", MediaType.APPLICATION_JSON));

		assertThat(client.person(31).path("id").asInt()).isEqualTo(31);
		server.verify();
	}

	@Test
	void personBiographyUsesRequestedLanguage() {
		server.expect(requestTo("https://tmdb.test/3/person/31?language=en-US"))
			.andRespond(withSuccess("{\"biography\":\"Actor.\"}", MediaType.APPLICATION_JSON));

		assertThat(client.personBiography(31, "en-US")).isEqualTo("Actor.");
		server.verify();
	}

	@Test
	void notFoundIsTranslated() {
		server.expect(requestTo("https://tmdb.test/3/movie/1?language=fr-FR&append_to_response=credits,videos,watch/providers,recommendations"))
			.andRespond(withStatus(HttpStatus.NOT_FOUND));

		assertThatThrownBy(() -> client.details(TitleType.MOVIE, 1)).isInstanceOf(TmdbNotFoundException.class);
	}

	@Test
	void serverErrorBecomesUpstreamExceptionWithoutToken() {
		server.expect(requestTo("https://tmdb.test/3/trending/all/week?language=fr-FR"))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED));

		assertThatThrownBy(() -> client.trending()).isInstanceOf(UpstreamException.class)
			.hasMessage("TMDB a répondu 401");
	}
}
