package com.lefilmla.back.daily;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyGameRepository extends JpaRepository<DailyGame, UUID> {

	Optional<DailyGame> findByUserIdAndGameDate(UUID userId, LocalDate gameDate);

	/** La partie, verrouillée jusqu'à la fin de la transaction : deux essais simultanés passent l'un après l'autre. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select g from DailyGame g where g.userId = :userId and g.gameDate = :date")
	Optional<DailyGame> findForUpdate(@Param("userId") UUID userId, @Param("date") LocalDate date);

	/** Crée la partie vide si elle n'existe pas ; 1 si elle a été créée. */
	@Modifying
	@Query(value = """
			insert into daily_game (user_id, game_date, guesses, attempts, status, archive, started_at)
			values (:userId, :date, cast(:guesses as jsonb), :attempts, :status, :archive, :now)
			on conflict (user_id, game_date) do nothing
			""", nativeQuery = true)
	int insertIfAbsent(@Param("userId") UUID userId, @Param("date") LocalDate date, @Param("guesses") String guesses,
			@Param("attempts") int attempts, @Param("status") String status, @Param("archive") boolean archive,
			@Param("now") Instant now);

	/** Parties terminées le jour même (hors archives), dans l'ordre des jours : base des statistiques du joueur. */
	List<DailyGame> findByUserIdAndGameDateBetween(UUID userId, LocalDate from, LocalDate to);

	List<DailyGame> findByUserIdAndArchiveFalseAndStatusNotOrderByGameDate(UUID userId, GameStatus status);
}
