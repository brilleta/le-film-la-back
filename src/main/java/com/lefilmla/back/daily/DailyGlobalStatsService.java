package com.lefilmla.back.daily;

import com.lefilmla.back.events.daily.DailyGameFinishedEvent;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DailyGlobalStatsService {

	private static final TypeReference<Map<String, Integer>> DISTRIBUTION = new TypeReference<>() {
	};

	private final DailyGlobalStatsRepository repository;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	public DailyGlobalStatsService(DailyGlobalStatsRepository repository, JsonMapper jsonMapper, Clock clock) {
		this.repository = repository;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/** @return false si l'événement avait déjà été compté (livraison « au moins une fois ») */
	@Transactional
	public boolean record(DailyGameFinishedEvent event) {
		if (repository.markRecorded(event.eventId(), event.gameDate(), clock.instant()) == 0) {
			return false;
		}
		repository.add(event.gameDate(), event.found() ? 1 : 0, event.attempts(), String.valueOf(event.attempts()),
				clock.instant());
		return true;
	}

	@Transactional(readOnly = true)
	public DailyGlobalStats stats(LocalDate date) {
		return repository.findById(date)
			.map(this::toStats)
			.orElseGet(() -> new DailyGlobalStats(date, 0, 0, 0, null, new TreeMap<>()));
	}

	@Transactional(readOnly = true)
	public Map<LocalDate, DailyGlobalStats> stats(LocalDate from, LocalDate to) {
		var result = new TreeMap<LocalDate, DailyGlobalStats>();
		repository.findByGameDateBetween(from, to).forEach(row -> result.put(row.getGameDate(), toStats(row)));
		return result;
	}

	private DailyGlobalStats toStats(DailyGameStats row) {
		SortedMap<Integer, Integer> distribution = new TreeMap<>();
		jsonMapper.readValue(row.getGuessDistribution(), DISTRIBUTION)
			.forEach((attempts, count) -> distribution.put(Integer.valueOf(attempts), count));
		double winRate = row.getPlayed() == 0 ? 0 : (double) row.getWon() / row.getPlayed();
		Double average = row.getWon() == 0 ? null : Math.round(10.0 * row.getTotalGuesses() / row.getWon()) / 10.0;
		return new DailyGlobalStats(row.getGameDate(), row.getPlayed(), row.getWon(), winRate, average, distribution);
	}
}
