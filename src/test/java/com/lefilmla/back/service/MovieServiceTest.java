package com.lefilmla.back.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.dto.TitleType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class MovieServiceTest {

	private static final JsonNode RESPONSE = JsonMapper.builder().build().readTree("""
			{"page":1,"results":[
			  {"id":1,"media_type":"movie","title":"Inception"},
			  {"id":2,"media_type":"person","name":"Nolan"},
			  {"id":3,"media_type":"tv","name":"Dark"}
			]}
			""");

	private final TmdbClient tmdbClient = mock(TmdbClient.class);

	private final MovieService service = new MovieService(tmdbClient);

	@Test
	void searchKeepsPeopleAndTmdbFormat() {
		when(tmdbClient.searchMulti("nolan")).thenReturn(RESPONSE);

		JsonNode result = service.search("nolan");

		assertThat(result.path("page").asInt()).isEqualTo(1);
		assertThat(result.path("results")).hasSize(3);
		assertThat(result.path("results").get(1).path("media_type").asString()).isEqualTo("person");
	}

	@Test
	void detailsKeepsOnlyFrenchWatchProviders() {
		when(tmdbClient.details(TitleType.MOVIE, 27205)).thenReturn(JsonMapper.builder().build().readTree("""
				{"id":27205,"title":"Inception","watch/providers":{"results":{
				  "FR":{"link":"https://www.themoviedb.org/movie/27205/watch?locale=FR","flatrate":[{"provider_id":8,"provider_name":"Netflix","logo_path":"/n.jpg"}]},
				  "US":{"link":"https://example.test/us","buy":[]}}}}
				"""));

		JsonNode details = service.details(TitleType.MOVIE, 27205);

		assertThat(details.has("watch/providers")).isFalse();
		assertThat(details.path("watch_providers").path("flatrate").get(0).path("provider_name").asString()).isEqualTo("Netflix");
		assertThat(details.path("watch_providers").has("buy")).isFalse();
		assertThat(details.path("title").asString()).isEqualTo("Inception");
	}

	@Test
	void detailsWithoutFrenchOffersHasNullWatchProviders() {
		when(tmdbClient.details(TitleType.TV, 1)).thenReturn(JsonMapper.builder().build().readTree("""
				{"id":1,"watch/providers":{"results":{"US":{"link":"https://example.test/us"}}}}
				"""));

		assertThat(service.details(TitleType.TV, 1).path("watch_providers").isNull()).isTrue();
	}

	@Test
	void trendingRemovesPeople() {
		when(tmdbClient.trending()).thenReturn(RESPONSE);

		assertThat(service.trending().path("results")).hasSize(2);
	}
}
