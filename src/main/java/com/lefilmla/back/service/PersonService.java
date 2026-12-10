package com.lefilmla.back.service;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@Service
public class PersonService {

	/** TMDB n'a souvent pas de biographie en français : on se rabat sur l'anglais. */
	static final String FALLBACK_LANGUAGE = "en-US";

	private final TmdbClient tmdbClient;

	public PersonService(TmdbClient tmdbClient) {
		this.tmdbClient = tmdbClient;
	}

	/**
	 * Personne au format TMDB, plus {@code biography_language} : {@code "en"} quand la biographie vient de la langue de
	 * repli, absent sinon.
	 */
	@Cacheable(cacheNames = CacheConfig.TMDB, key = "'person:' + #id")
	public JsonNode person(long id) {
		ObjectNode person = (ObjectNode) tmdbClient.person(id).deepCopy();
		if (person.path("biography").asString("").isBlank()) {
			String fallback = tmdbClient.personBiography(id, FALLBACK_LANGUAGE);
			if (!fallback.isBlank()) {
				person.put("biography", fallback);
				person.put("biography_language", "en");
			}
		}
		return person;
	}
}
