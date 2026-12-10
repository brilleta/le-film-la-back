package com.lefilmla.back.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lefilmla.back.client.TmdbClient;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class PersonServiceTest {

	private final TmdbClient tmdbClient = mock(TmdbClient.class);

	private final PersonService service = new PersonService(tmdbClient);

	private static JsonNode json(String content) {
		return JsonMapper.builder().build().readTree(content);
	}

	@Test
	void keepsFrenchBiographyWithoutFallbackCall() {
		when(tmdbClient.person(1)).thenReturn(json("""
				{"id":1,"name":"Juliette Binoche","biography":"Actrice française.","combined_credits":{"cast":[],"crew":[]}}
				"""));

		JsonNode person = service.person(1);

		assertThat(person.path("biography").asString()).isEqualTo("Actrice française.");
		assertThat(person.has("biography_language")).isFalse();
		assertThat(person.path("combined_credits").has("cast")).isTrue();
		verify(tmdbClient, never()).personBiography(anyLong(), anyString());
	}

	@Test
	void fallsBackToEnglishBiographyWhenFrenchIsBlank() {
		when(tmdbClient.person(2)).thenReturn(json("""
				{"id":2,"name":"Cillian Murphy","biography":"  "}
				"""));
		when(tmdbClient.personBiography(2, "en-US")).thenReturn("Irish actor.");

		JsonNode person = service.person(2);

		assertThat(person.path("biography").asString()).isEqualTo("Irish actor.");
		assertThat(person.path("biography_language").asString()).isEqualTo("en");
	}

	@Test
	void leavesBiographyEmptyWhenNoLanguageHasOne() {
		when(tmdbClient.person(3)).thenReturn(json("""
				{"id":3,"name":"Inconnu","biography":""}
				"""));
		when(tmdbClient.personBiography(3, "en-US")).thenReturn("");

		JsonNode person = service.person(3);

		assertThat(person.path("biography").asString()).isEmpty();
		assertThat(person.has("biography_language")).isFalse();
	}
}
