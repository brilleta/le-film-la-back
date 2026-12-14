package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

class TaglineHintTest {

	private static ObjectNode amelie() {
		return (ObjectNode) DailyTestData.JSON.readTree("""
				{"title":"Le Fabuleux Destin d'Amélie Poulain","original_title":"Le Fabuleux Destin d'Amélie Poulain",
				 "tagline":"",
				 "overview":"Amélie, une jeune serveuse de Montmartre, découvre une boîte cachée. Elle décide de rendre son trésor à son propriétaire et de changer la vie des autres. Nino, lui, collectionne les photos.",
				 "credits":{
				  "cast":[{"name":"Audrey Tautou","character":"Amélie Poulain"},{"name":"Mathieu Kassovitz","character":"Nino Quincampoix"}],
				  "crew":[{"name":"Jean-Pierre Jeunet","job":"Director"},{"name":"Yann Tiersen","job":"Original Music Composer"}]}}
				""");
	}

	@Test
	void taglineIsPreferredAndMasked() {
		ObjectNode movie = amelie();
		movie.put("tagline", "Amélie va changer votre vie, dit Jeunet.");

		assertThat(TaglineHint.of(movie, 10)).isEqualTo("███ va changer votre vie, dit ███.");
	}

	@Test
	void withoutTaglineTheFirstThirdOfTheOverviewIsUsedWithoutNames() {
		String hint = TaglineHint.of(amelie(), 10);

		assertThat(hint).startsWith("███, une jeune serveuse de Montmartre, découvre une boîte cachée")
			.endsWith("…")
			.doesNotContain("Amélie", "Nino");
		assertThat(hint.length()).isLessThan(amelie().path("overview").asString().length() / 2);
	}

	@Test
	void characterWithSeveralNamesIsMaskedUnderEachName() {
		ObjectNode movie = (ObjectNode) DailyTestData.JSON.readTree("""
				{"title":"Matrix","tagline":"Thomas Anderson croit être un simple programmeur. Neo sait que non. Néon.",
				 "credits":{"cast":[{"name":"Keanu Reeves","character":"Thomas A. Anderson / Neo"}],"crew":[]}}
				""");

		assertThat(TaglineHint.of(movie, 10))
			.isEqualTo("███ ███ croit être un simple programmeur. ███ sait que non. Néon.");
	}

	@Test
	void maskingIgnoresCaseButNotPartsOfWords() {
		assertThat(TaglineHint.mask("MATRIX, matrixien et la matrice", java.util.Set.of("Matrix")))
			.isEqualTo("███, matrixien et la matrice");
	}

	@Test
	void shortWordsOfANameAreKeptWhenAlone() {
		ObjectNode movie = (ObjectNode) DailyTestData.JSON.readTree("""
				{"title":"Le Roi Lion","tagline":"Le roi est mort, vive le roi.","credits":{"cast":[],"crew":[]}}
				""");

		assertThat(TaglineHint.of(movie, 10)).isEqualTo("Le ███ est mort, vive le ███.");
	}

	@Test
	void onlyTopBilledActorsAreMasked() {
		ObjectNode movie = (ObjectNode) DailyTestData.JSON.readTree("""
				{"title":"X","tagline":"Avec Alice et Bob.",
				 "credits":{"cast":[{"name":"Alice","character":""},{"name":"Bob","character":""}],"crew":[]}}
				""");

		assertThat(TaglineHint.of(movie, 1)).isEqualTo("Avec ███ et Bob.");
	}

	@Test
	void noTaglineNorOverviewGivesNull() {
		assertThat(TaglineHint.of(DailyTestData.JSON.readTree("{\"title\":\"X\",\"tagline\":null}"), 10)).isNull();
	}

	@Test
	void firstThirdCutsAtTheEndOfAWord() {
		assertThat(TaglineHint.firstThird("abc defghi jkl mno pqr")).isEqualTo("abc defghi…");
		assertThat(TaglineHint.firstThird("court")).isEqualTo("court");
	}
}
