package com.lefilmla.back.daily;

import com.lefilmla.back.exception.InvalidRequestException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Archives d'un joueur connecté : tous les jours de jeu passés, joués ou non. */
@Service
public class PlayerArchiveService {

	static final int DEFAULT_DAYS = 30;

	static final int MAX_DAYS = 366;

	private final DailyGameRepository repository;

	private final DailyCalendar calendar;

	public PlayerArchiveService(DailyGameRepository repository, DailyCalendar calendar) {
		this.repository = repository;
		this.calendar = calendar;
	}

	/**
	 * Jours de {@code from} à {@code to} inclus, ramenés entre le premier jour du jeu et aujourd'hui (jamais de jour
	 * futur). Par défaut : les {@value #DEFAULT_DAYS} derniers jours jusqu'à {@code to}.
	 */
	@Transactional(readOnly = true)
	public ArchivePage days(UUID userId, LocalDate from, LocalDate to) {
		LocalDate today = calendar.today();
		LocalDate end = to == null || to.isAfter(today) ? today : to;
		LocalDate start = from == null ? end.minusDays(DEFAULT_DAYS - 1) : from;
		if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
			throw new InvalidRequestException("Période trop longue (" + MAX_DAYS + " jours max.)");
		}
		if (start.isBefore(calendar.firstGameDate())) {
			start = calendar.firstGameDate();
		}
		List<ArchiveDay> days = new ArrayList<>();
		if (!start.isAfter(end)) {
			Map<LocalDate, DailyGame> games = repository.findByUserIdAndGameDateBetween(userId, start, end)
				.stream()
				.collect(Collectors.toMap(DailyGame::getGameDate, Function.identity()));
			for (LocalDate date = end; !date.isBefore(start); date = date.minusDays(1)) {
				DailyGame game = games.get(date);
				days.add(game == null ? new ArchiveDay(date, calendar.gameNumber(date), null, 0, null, false)
						: new ArchiveDay(date, calendar.gameNumber(date), game.getStatus(), game.getAttempts(),
								game.getScore(), game.isArchive()));
			}
		}
		return new ArchivePage(days, calendar.firstGameDate());
	}
}
