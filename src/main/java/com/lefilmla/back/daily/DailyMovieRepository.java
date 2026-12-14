package com.lefilmla.back.daily;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface DailyMovieRepository extends JpaRepository<DailyMovie, LocalDate> {

	/**
	 * Enregistre le film d'une date sauf si elle en a déjà un ; renvoie 1 si la ligne a été écrite. En cas de
	 * tirage concurrent, le perdant n'écrit rien et relit la ligne du gagnant.
	 */
	@Transactional
	@Modifying
	@Query(value = """
			insert into daily_movie (game_date, tmdb_id, source, created_at, created_by)
			values (:date, :tmdbId, :source, :now, :createdBy)
			on conflict (game_date) do nothing
			""", nativeQuery = true)
	int insertIfAbsent(@Param("date") LocalDate date, @Param("tmdbId") long tmdbId, @Param("source") String source,
			@Param("now") Instant now, @Param("createdBy") UUID createdBy);

	/** Film choisi par un admin : remplace le film déjà prévu à cette date, s'il y en a un. */
	@Transactional
	@Modifying
	@Query(value = """
			insert into daily_movie (game_date, tmdb_id, source, created_at, created_by)
			values (:date, :tmdbId, 'ADMIN', :now, :createdBy)
			on conflict (game_date) do update
			set tmdb_id = excluded.tmdb_id, source = 'ADMIN', created_at = excluded.created_at,
			    created_by = excluded.created_by
			""", nativeQuery = true)
	void force(@Param("date") LocalDate date, @Param("tmdbId") long tmdbId, @Param("now") Instant now,
			@Param("createdBy") UUID createdBy);

	List<DailyMovie> findByGameDateBetweenOrderByGameDate(LocalDate from, LocalDate to);
}
