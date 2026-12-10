package com.lefilmla.back.service;

import com.lefilmla.back.client.TmdbClient;
import com.lefilmla.back.config.CacheConfig;
import com.lefilmla.back.dto.TitleType;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

@Service
public class MovieService {

	private final TmdbClient tmdbClient;

	public MovieService(TmdbClient tmdbClient) {
		this.tmdbClient = tmdbClient;
	}

	@Cacheable(cacheNames = CacheConfig.TMDB, key = "T(com.lefilmla.back.service.MovieService).searchCacheKey(#query)")
	/** Films, séries et personnes, tels que TMDB les renvoie (champ {@code media_type}). */
	public JsonNode search(String query) {
		return tmdbClient.searchMulti(query);
	}

	/** Clé de cache de {@link #search}, partagée avec le suivi des recherches pour détecter les hits. */
	public static String searchCacheKey(String query) {
		return "search:" + query;
	}

	/** Pays des offres de streaming affichées (TMDB les donne pour tous les pays, via JustWatch). */
	static final String WATCH_REGION = "FR";

	/**
	 * Fiche TMDB ; {@code watch/providers} (tous les pays) est remplacé par {@code watch_providers} : les offres
	 * françaises ({@code link}, {@code flatrate}, {@code rent}, {@code buy}) ou {@code null} s'il n'y en a pas.
	 */
	@Cacheable(cacheNames = CacheConfig.TMDB, key = "'details:' + #type + ':' + #id")
	public JsonNode details(TitleType type, long id) {
		ObjectNode details = (ObjectNode) tmdbClient.details(type, id).deepCopy();
		JsonNode providers = details.path("watch/providers").path("results").path(WATCH_REGION);
		details.remove("watch/providers");
		details.set("watch_providers", providers.isObject() ? providers : JsonNodeFactory.instance.nullNode());
		return details;
	}

	@Cacheable(cacheNames = CacheConfig.TMDB, key = "'trending'")
	public JsonNode trending() {
		return withoutPeople(tmdbClient.trending());
	}

	private JsonNode withoutPeople(JsonNode response) {
		ArrayNode kept = JsonNodeFactory.instance.arrayNode();
		for (JsonNode result : response.path("results")) {
			if (!"person".equals(result.path("media_type").asString(""))) {
				kept.add(result);
			}
		}
		ObjectNode filtered = (ObjectNode) response.deepCopy();
		filtered.set("results", kept);
		return filtered;
	}
}
