package com.lefilmla.back.daily;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Statistiques du joueur connecté, calculées depuis ses parties du jour même (les archives ne comptent pas). */
@Service
public class PlayerStatsService {

	private final DailyGameRepository repository;

	private final DailyCalendar calendar;

	public PlayerStatsService(DailyGameRepository repository, DailyCalendar calendar) {
		this.repository = repository;
		this.calendar = calendar;
	}

	@Transactional(readOnly = true)
	public PlayerStats stats(UUID userId) {
		List<DailyGame> games = repository.findByUserIdAndArchiveFalseAndStatusNotOrderByGameDate(userId,
				GameStatus.IN_PROGRESS);
		return compute(games, calendar.today());
	}

	/** {@code games} : parties terminées, hors archives, dans l'ordre des jours. */
	static PlayerStats compute(List<DailyGame> games, LocalDate today) {
		int won = 0;
		TreeMap<Integer, Integer> distribution = new TreeMap<>();
		int bestStreak = 0;
		int streak = 0;
		LocalDate previousWin = null;
		for (DailyGame game : games) {
			if (game.getStatus() != GameStatus.WON) {
				streak = 0;
				previousWin = null;
				continue;
			}
			won++;
			distribution.merge(game.getAttempts(), 1, Integer::sum);
			streak = previousWin != null && previousWin.plusDays(1).equals(game.getGameDate()) ? streak + 1 : 1;
			previousWin = game.getGameDate();
			bestStreak = Math.max(bestStreak, streak);
		}
		return new PlayerStats(games.size(), won, games.isEmpty() ? 0 : (double) won / games.size(),
				currentStreak(games, today), bestStreak, distribution);
	}

	/**
	 * Victoires consécutives jusqu'à aujourd'hui ; si la partie du jour n'est pas encore finie, la série d'hier tient
	 * toujours. Un abandon ou un jour sans partie la remet à zéro.
	 */
	private static int currentStreak(List<DailyGame> games, LocalDate today) {
		Map<LocalDate, DailyGame> byDate = games.stream()
			.collect(Collectors.toMap(DailyGame::getGameDate, Function.identity()));
		LocalDate day = byDate.containsKey(today) ? today : today.minusDays(1);
		int streak = 0;
		while (byDate.containsKey(day) && byDate.get(day).getStatus() == GameStatus.WON) {
			streak++;
			day = day.minusDays(1);
		}
		return streak;
	}
}
