package com.lefilmla.back.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lefilmla.back.TestcontainersConfiguration;
import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.exception.TmdbNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class PersonControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TmdbClient tmdbClient;

	@Test
	void personIsPublicAndKeepsTmdbFormat() throws Exception {
		when(tmdbClient.person(31)).thenReturn(JsonMapper.builder().build().readTree("""
				{"id":31,"name":"Tom Hanks","biography":"Acteur américain.",
				 "combined_credits":{"cast":[{"id":13,"media_type":"movie","title":"Forrest Gump"}],"crew":[]}}
				"""));

		mockMvc.perform(get("/api/people/31"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Tom Hanks"))
			.andExpect(jsonPath("$.combined_credits.cast[0].title").value("Forrest Gump"));
	}

	@Test
	void unknownPersonIsNotFound() throws Exception {
		when(tmdbClient.person(404404)).thenThrow(new TmdbNotFoundException());

		mockMvc.perform(get("/api/people/404404"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error").value("NOT_FOUND"));
	}

	@Test
	void nonNumericIdIsRejected() throws Exception {
		mockMvc.perform(get("/api/people/abc")).andExpect(status().isBadRequest());
	}
}
