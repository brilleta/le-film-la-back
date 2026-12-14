package com.lefilmla.back.daily;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyCandidateRepository extends JpaRepository<DailyCandidate, Long> {

	/** Candidats d'une catégorie qui n'ont pas été joués (ni prévus) depuis {@code since}. */
	@Query("""
			select c.tmdbId from DailyCandidate c
			where c.category = :category
			and c.tmdbId not in (select m.tmdbId from DailyMovie m where m.gameDate > :since)
			""")
	List<Long> findPlayable(@Param("category") CandidateCategory category, @Param("since") LocalDate since);

	/** Retire les candidats que le dernier rafraîchissement n'a pas retrouvés. */
	@Modifying
	@Query("delete from DailyCandidate c where c.refreshedAt < :refreshedAt")
	int deleteRefreshedBefore(@Param("refreshedAt") Instant refreshedAt);
}
