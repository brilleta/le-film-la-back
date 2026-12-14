package com.lefilmla.back.daily;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DailyGlobalStatsRepository extends JpaRepository<DailyGameStats, LocalDate> {

	/** @return 0 si l'événement a déjà été compté */
	@Modifying
	@Query(value = """
			INSERT INTO daily_game_stats_event (event_id, game_date, recorded_at)
			VALUES (:eventId, :gameDate, :now)
			ON CONFLICT (event_id) DO NOTHING""", nativeQuery = true)
	int markRecorded(UUID eventId, LocalDate gameDate, Instant now);

	/**
	 * Ajoute une partie aux compteurs du jour, en une instruction (sûre si deux consommateurs comptent le même
	 * jour). {@code wonCount} vaut 0 ou 1 ; une partie abandonnée ne touche ni les essais ni la répartition.
	 */
	@Modifying
	@Query(value = """
			INSERT INTO daily_game_stats (game_date, played, won, total_guesses, guess_distribution, updated_at)
			VALUES (:gameDate, 1, :wonCount, :wonCount * :attempts,
			        CASE WHEN :wonCount = 1 THEN jsonb_build_object(:attemptsKey, 1) ELSE '{}'::jsonb END, :now)
			ON CONFLICT (game_date) DO UPDATE SET
			    played = daily_game_stats.played + 1,
			    won = daily_game_stats.won + EXCLUDED.won,
			    total_guesses = daily_game_stats.total_guesses + EXCLUDED.total_guesses,
			    guess_distribution = CASE WHEN EXCLUDED.won = 1
			        THEN jsonb_set(daily_game_stats.guess_distribution, ARRAY[:attemptsKey],
			                       to_jsonb(coalesce((daily_game_stats.guess_distribution ->> :attemptsKey)::int, 0) + 1))
			        ELSE daily_game_stats.guess_distribution END,
			    updated_at = EXCLUDED.updated_at""", nativeQuery = true)
	void add(LocalDate gameDate, int wonCount, int attempts, String attemptsKey, Instant now);

	List<DailyGameStats> findByGameDateBetween(LocalDate from, LocalDate to);
}
