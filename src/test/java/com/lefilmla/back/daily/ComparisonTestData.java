package com.lefilmla.back.daily;

import tools.jackson.databind.node.ObjectNode;

/** Films TMDB complets et modifiables pour les tests de comparaison. */
final class ComparisonTestData {

	static final ComparisonProperties THRESHOLDS = new ComparisonProperties(10, 3, 5, 15, 0.3, 1.0, 0.10, 0.50);

	private ComparisonTestData() {
	}

	/** Un film complet : chaque test retouche les champs qui l'intéressent. */
	static ObjectNode movie(long id) {
		return (ObjectNode) DailyTestData.JSON.readTree("""
				{"id":%d,"title":"Film %d","release_date":"2000-06-15","poster_path":"/p%d.jpg",
				 "genres":[{"id":28,"name":"Action"},{"id":878,"name":"Science-Fiction"}],
				 "production_countries":[{"iso_3166_1":"US","name":"United States of America"}],
				 "original_language":"en","runtime":120,"vote_average":7.5,"vote_count":1000,"revenue":100000000,
				 "production_companies":[{"id":1,"name":"Warner"}],
				 "belongs_to_collection":{"id":10,"name":"Saga"},
				 "credits":{
				  "cast":[{"id":100,"name":"Acteur A"},{"id":101,"name":"Acteur B"}],
				  "crew":[{"id":200,"name":"Réal A","job":"Director","department":"Directing"},
				          {"id":300,"name":"Comp A","job":"Original Music Composer","department":"Sound"},
				          {"id":400,"name":"Scén A","job":"Screenplay","department":"Writing"}]}}
				""".formatted(id, id, id));
	}

	static MovieFacts facts(ObjectNode movie) {
		return MovieFacts.from(movie, THRESHOLDS.castSize());
	}
}
