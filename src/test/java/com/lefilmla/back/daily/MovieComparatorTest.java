package com.lefilmla.back.daily;

import static com.lefilmla.back.daily.ComparisonTestData.movie;
import static org.assertj.core.api.Assertions.assertThat;

import com.lefilmla.back.daily.Criterion.Direction;
import com.lefilmla.back.daily.Criterion.Item;
import com.lefilmla.back.daily.Criterion.Key;
import com.lefilmla.back.daily.Criterion.Status;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class MovieComparatorTest {

	private final MovieComparator comparator = new MovieComparator(ComparisonTestData.THRESHOLDS);

	private final ObjectNode mystery = movie(1);

	private final ObjectNode guess = movie(2);

	private Criterion criterion(Key key) {
		return comparator.compare(ComparisonTestData.facts(guess), ComparisonTestData.facts(mystery))
			.stream()
			.filter(c -> c.key() == key)
			.findFirst()
			.orElseThrow();
	}

	private static void people(ObjectNode movie, String list, String json) {
		((ObjectNode) movie.get("credits")).set(list, DailyTestData.JSON.readTree(json));
	}

	@Test
	void returnsThe13CriteriaInDisplayOrder() {
		assertThat(comparator.compare(ComparisonTestData.facts(guess), ComparisonTestData.facts(mystery)))
			.extracting(Criterion::key)
			.containsExactly(Key.values());
	}

	@Test
	void findingTheMovieMakesEveryCriterionCorrect() {
		mystery.putNull("belongs_to_collection");
		mystery.put("revenue", 0);

		List<Criterion> criteria = comparator.compare(ComparisonTestData.facts(mystery),
				ComparisonTestData.facts(mystery));

		assertThat(criteria).allSatisfy(c -> {
			assertThat(c.status()).isEqualTo(Status.CORRECT);
			assertThat(c.direction()).isNull();
			assertThat(c.items()).allMatch(Item::common);
		});
	}

	// --- Année

	@ParameterizedTest
	@CsvSource({ "2000, CORRECT, ", "2003, PARTIAL, LOWER", "1997, PARTIAL, HIGHER", "2004, WRONG, LOWER",
			"1996, WRONG, HIGHER" })
	void yearIsCorrectWhenEqualAndPartialWithin3Years(int guessYear, Status status, Direction direction) {
		guess.put("release_date", guessYear + "-01-01");

		Criterion year = criterion(Key.YEAR);

		assertThat(year.status()).isEqualTo(status);
		assertThat(year.direction()).isEqualTo(direction);
		assertThat(year.value()).isEqualTo(String.valueOf(guessYear));
	}

	@Test
	void yearIsUnknownWithoutReleaseDate() {
		mystery.put("release_date", "");
		assertThat(criterion(Key.YEAR).status()).isEqualTo(Status.UNKNOWN);
		assertThat(criterion(Key.YEAR).direction()).isNull();
	}

	// --- Genres

	@Test
	void sameGenresAreCorrect() {
		assertThat(criterion(Key.GENRES).status()).isEqualTo(Status.CORRECT);
	}

	@Test
	void oneCommonGenreIsPartialAndHighlighted() {
		guess.set("genres", DailyTestData.JSON.readTree("[{\"id\":28,\"name\":\"Action\"},{\"id\":35,\"name\":\"Comédie\"}]"));

		Criterion genres = criterion(Key.GENRES);

		assertThat(genres.status()).isEqualTo(Status.PARTIAL);
		assertThat(genres.items()).containsExactly(new Item("Action", true), new Item("Comédie", false));
	}

	@Test
	void subsetOfGenresIsOnlyPartial() {
		guess.set("genres", DailyTestData.JSON.readTree("[{\"id\":28,\"name\":\"Action\"}]"));
		assertThat(criterion(Key.GENRES).status()).isEqualTo(Status.PARTIAL);
	}

	@Test
	void noCommonGenreIsWrong() {
		guess.set("genres", DailyTestData.JSON.readTree("[{\"id\":35,\"name\":\"Comédie\"}]"));
		assertThat(criterion(Key.GENRES).status()).isEqualTo(Status.WRONG);
	}

	@Test
	void movieWithoutGenreGivesUnknown() {
		mystery.putArray("genres");
		assertThat(criterion(Key.GENRES).status()).isEqualTo(Status.UNKNOWN);
	}

	// --- Réalisateurs

	@Test
	void oneCommonDirectorIsCorrect() {
		people(guess, "crew", """
				[{"id":200,"name":"Réal A","job":"Director"},{"id":201,"name":"Réal B","job":"Director"}]""");

		Criterion directors = criterion(Key.DIRECTORS);

		assertThat(directors.status()).isEqualTo(Status.CORRECT);
		assertThat(directors.items()).containsExactly(new Item("Réal A", true), new Item("Réal B", false));
	}

	@Test
	void otherDirectorIsWrongAndShowsTheGuessDirectorOnly() {
		people(guess, "crew", "[{\"id\":201,\"name\":\"Réal B\",\"job\":\"Director\"}]");

		Criterion directors = criterion(Key.DIRECTORS);

		assertThat(directors.status()).isEqualTo(Status.WRONG);
		assertThat(directors.items()).containsExactly(new Item("Réal B", false));
	}

	@Test
	void movieWithoutDirectorGivesUnknown() {
		people(guess, "crew", "[]");
		assertThat(criterion(Key.DIRECTORS).status()).isEqualTo(Status.UNKNOWN);
	}

	// --- Acteurs

	@Test
	void commonActorIsPartialAndOnlyCommonActorsAreShown() {
		people(guess, "cast", "[{\"id\":101,\"name\":\"Acteur B\"},{\"id\":102,\"name\":\"Acteur C\"}]");

		Criterion cast = criterion(Key.CAST);

		assertThat(cast.status()).isEqualTo(Status.PARTIAL);
		assertThat(cast.items()).containsExactly(new Item("Acteur B", true));
	}

	@Test
	void commonActorComesWithTheGuessPhoto() {
		people(guess, "cast", "[{\"id\":101,\"name\":\"Acteur B\",\"profile_path\":\"/b.jpg\"}]");

		assertThat(criterion(Key.CAST).items()).containsExactly(new Item("Acteur B", true, "/b.jpg"));
	}

	@Test
	void itemWithoutPhotoKeepsTheJsonOfSavedGames() {
		JsonMapper json = JsonMapper.builder().build();

		assertThat(json.writeValueAsString(new Item("Action", false))).isEqualTo("{\"label\":\"Action\",\"common\":false}");
		assertThat(json.readValue("{\"label\":\"Acteur B\",\"common\":true}", Item.class))
			.isEqualTo(new Item("Acteur B", true));
	}

	@Test
	void sameCastIsStillOnlyPartial() {
		assertThat(criterion(Key.CAST).status()).isEqualTo(Status.PARTIAL);
	}

	@Test
	void noCommonActorIsWrongAndShowsNobody() {
		people(guess, "cast", "[{\"id\":102,\"name\":\"Acteur C\"}]");

		Criterion cast = criterion(Key.CAST);

		assertThat(cast.status()).isEqualTo(Status.WRONG);
		assertThat(cast.items()).isEmpty();
	}

	@Test
	void actorBeyondTheTop10DoesNotCount() {
		ArrayNode cast = ((ObjectNode) mystery.get("credits")).putArray("cast");
		for (int i = 0; i < 10; i++) {
			cast.addObject().put("id", 1000 + i).put("name", "Acteur " + i);
		}
		cast.addObject().put("id", 101).put("name", "Acteur B");

		assertThat(criterion(Key.CAST).status()).isEqualTo(Status.WRONG);
	}

	// --- Pays

	@Test
	void sameCountriesAreCorrectAndOneInCommonIsPartial() {
		assertThat(criterion(Key.COUNTRIES).status()).isEqualTo(Status.CORRECT);

		guess.set("production_countries",
				DailyTestData.JSON.readTree("[{\"iso_3166_1\":\"US\"},{\"iso_3166_1\":\"FR\"}]"));
		Criterion countries = criterion(Key.COUNTRIES);
		assertThat(countries.status()).isEqualTo(Status.PARTIAL);
		assertThat(countries.items()).containsExactly(new Item("US", true), new Item("FR", false));
	}

	@Test
	void noCommonCountryIsWrong() {
		guess.set("production_countries", DailyTestData.JSON.readTree("[{\"iso_3166_1\":\"FR\"}]"));
		assertThat(criterion(Key.COUNTRIES).status()).isEqualTo(Status.WRONG);
	}

	// --- Langue

	@Test
	void languageIsCorrectOnlyWhenIdentical() {
		assertThat(criterion(Key.LANGUAGE).status()).isEqualTo(Status.CORRECT);
		guess.put("original_language", "fr");
		assertThat(criterion(Key.LANGUAGE)).satisfies(c -> {
			assertThat(c.status()).isEqualTo(Status.WRONG);
			assertThat(c.value()).isEqualTo("fr");
		});
	}

	// --- Durée

	@ParameterizedTest
	@CsvSource({ "120, CORRECT, ", "115, CORRECT, HIGHER", "125, CORRECT, LOWER", "106, PARTIAL, HIGHER",
			"135, PARTIAL, LOWER", "104, WRONG, HIGHER", "136, WRONG, LOWER" })
	void runtimeIsCorrectWithin5MinutesAndPartialWithin15(int minutes, Status status, Direction direction) {
		guess.put("runtime", minutes);

		Criterion runtime = criterion(Key.RUNTIME);

		assertThat(runtime.status()).isEqualTo(status);
		assertThat(runtime.direction()).isEqualTo(direction);
	}

	@Test
	void runtimeIsUnknownWhenZero() {
		guess.put("runtime", 0);
		assertThat(criterion(Key.RUNTIME)).satisfies(c -> {
			assertThat(c.status()).isEqualTo(Status.UNKNOWN);
			assertThat(c.value()).isNull();
		});
	}

	// --- Note

	@ParameterizedTest
	@CsvSource({ "7.5, CORRECT, ", "7.2, CORRECT, HIGHER", "7.8, CORRECT, LOWER", "6.5, PARTIAL, HIGHER",
			"8.5, PARTIAL, LOWER", "6.4, WRONG, HIGHER", "8.6, WRONG, LOWER" })
	void ratingIsCorrectWithin03AndPartialWithin1(double rating, Status status, Direction direction) {
		guess.put("vote_average", rating);

		Criterion criterion = criterion(Key.RATING);

		assertThat(criterion.status()).isEqualTo(status);
		assertThat(criterion.direction()).isEqualTo(direction);
		assertThat(criterion.value()).isEqualTo(String.format(java.util.Locale.ROOT, "%.1f", rating));
	}

	@Test
	void ratingWithoutVotesIsUnknown() {
		mystery.put("vote_count", 0);
		assertThat(criterion(Key.RATING).status()).isEqualTo(Status.UNKNOWN);
	}

	// --- Box-office

	@ParameterizedTest
	@CsvSource({ "100000000, CORRECT, ", "90000000, CORRECT, HIGHER", "110000000, CORRECT, LOWER",
			"50000000, PARTIAL, HIGHER", "150000000, PARTIAL, LOWER", "49999999, WRONG, HIGHER",
			"150000001, WRONG, LOWER" })
	void revenueIsCorrectWithin10PercentAndPartialWithin50(long revenue, Status status, Direction direction) {
		guess.put("revenue", revenue);

		Criterion criterion = criterion(Key.REVENUE);

		assertThat(criterion.status()).isEqualTo(status);
		assertThat(criterion.direction()).isEqualTo(direction);
	}

	@Test
	void unknownRevenueOnEitherSideIsUnknown() {
		mystery.put("revenue", 0);
		assertThat(criterion(Key.REVENUE)).satisfies(c -> {
			assertThat(c.status()).isEqualTo(Status.UNKNOWN);
			assertThat(c.direction()).isNull();
			assertThat(c.value()).isEqualTo("100000000");
		});
		mystery.put("revenue", 100_000_000);
		guess.put("revenue", 0);
		assertThat(criterion(Key.REVENUE).status()).isEqualTo(Status.UNKNOWN);
	}

	// --- Compositeur

	@Test
	void commonComposerIsCorrectOtherwiseWrong() {
		assertThat(criterion(Key.COMPOSER).status()).isEqualTo(Status.CORRECT);
		people(guess, "crew", "[{\"id\":301,\"name\":\"Comp B\",\"job\":\"Original Music Composer\"}]");
		assertThat(criterion(Key.COMPOSER).status()).isEqualTo(Status.WRONG);
	}

	@Test
	void movieWithoutComposerGivesUnknown() {
		people(mystery, "crew", "[{\"id\":200,\"name\":\"Réal A\",\"job\":\"Director\"}]");
		assertThat(criterion(Key.COMPOSER).status()).isEqualTo(Status.UNKNOWN);
	}

	// --- Scénaristes

	@Test
	void commonWriterIsPartialAndOnlyCommonWritersAreShown() {
		people(guess, "crew", """
				[{"id":400,"name":"Scén A","job":"Novel","department":"Writing"},
				 {"id":401,"name":"Scén B","job":"Screenplay","department":"Writing"}]""");

		Criterion writers = criterion(Key.WRITERS);

		assertThat(writers.status()).isEqualTo(Status.PARTIAL);
		assertThat(writers.items()).containsExactly(new Item("Scén A", true));
	}

	@Test
	void noCommonWriterIsWrong() {
		people(guess, "crew", "[{\"id\":401,\"name\":\"Scén B\",\"job\":\"Screenplay\",\"department\":\"Writing\"}]");
		assertThat(criterion(Key.WRITERS).status()).isEqualTo(Status.WRONG);
		assertThat(criterion(Key.WRITERS).items()).isEmpty();
	}

	// --- Studios

	@Test
	void commonStudioIsPartialOtherwiseWrong() {
		guess.set("production_companies",
				DailyTestData.JSON.readTree("[{\"id\":1,\"name\":\"Warner\"},{\"id\":2,\"name\":\"Legendary\"}]"));
		assertThat(criterion(Key.STUDIOS)).satisfies(c -> {
			assertThat(c.status()).isEqualTo(Status.PARTIAL);
			assertThat(c.items()).containsExactly(new Item("Warner", true));
		});
		guess.set("production_companies", DailyTestData.JSON.readTree("[{\"id\":2,\"name\":\"Legendary\"}]"));
		assertThat(criterion(Key.STUDIOS).status()).isEqualTo(Status.WRONG);
	}

	@Test
	void movieWithoutStudioGivesUnknown() {
		guess.putArray("production_companies");
		assertThat(criterion(Key.STUDIOS).status()).isEqualTo(Status.UNKNOWN);
	}

	// --- Saga

	@Test
	void sameCollectionIsCorrect() {
		assertThat(criterion(Key.COLLECTION)).satisfies(c -> {
			assertThat(c.status()).isEqualTo(Status.CORRECT);
			assertThat(c.value()).isEqualTo("Saga");
		});
	}

	@Test
	void otherCollectionIsWrong() {
		guess.set("belongs_to_collection", DailyTestData.JSON.readTree("{\"id\":11,\"name\":\"Autre saga\"}"));
		assertThat(criterion(Key.COLLECTION).status()).isEqualTo(Status.WRONG);
	}

	@Test
	void missingCollectionIsWrongNeverUnknownSoTheMysteryDoesNotLeak() {
		mystery.putNull("belongs_to_collection");
		assertThat(criterion(Key.COLLECTION).status()).isEqualTo(Status.WRONG);

		guess.putNull("belongs_to_collection");
		assertThat(criterion(Key.COLLECTION)).satisfies(c -> {
			assertThat(c.status()).isEqualTo(Status.WRONG);
			assertThat(c.value()).isNull();
		});
	}
}
