package com.lefilmla.back.daily;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Réglages et films TMDB factices pour les tests du film du jour. */
final class DailyTestData {

	static final JsonMapper JSON = JsonMapper.builder().build();

	private DailyTestData() {
	}

	static DailyGameProperties properties() {
		return new DailyGameProperties(ZoneId.of("Europe/Paris"), LocalDate.of(2026, 12, 15), false, 7, 365, 20,
				Map.of(CandidateCategory.CLASSIC, 60, CandidateCategory.FRENCH, 25, CandidateCategory.RECENT, 15),
				Set.of(99),
				new DailyGameProperties.Candidates(new DailyGameProperties.Popular(5000, 3),
						new DailyGameProperties.Popular(1000, 2),
						new DailyGameProperties.Recent(50, 90, 3, "FR")));
	}

	/** Détails TMDB d'un film jouable (affiche, casting, réalisateur). */
	static JsonNode eligibleMovie(long id) {
		return JSON.readTree("""
				{"id":%d,"title":"Film %d","adult":false,"poster_path":"/p%d.jpg","genres":[{"id":18,"name":"Drame"}],
				 "credits":{"cast":[{"id":1,"name":"Acteur"}],"crew":[{"id":2,"name":"Réal","job":"Director"}]}}
				""".formatted(id, id, id));
	}
}
