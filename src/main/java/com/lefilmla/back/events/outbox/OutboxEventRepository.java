package com.lefilmla.back.events.outbox;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

	/**
	 * Prochains événements à publier, dans l'ordre d'insertion. {@code FOR UPDATE SKIP LOCKED} :
	 * deux relais concurrents ne se bloquent pas et ne publient pas deux fois la même ligne.
	 */
	@Query(value = "select * from outbox_events where published_at is null order by id limit :limit for update skip locked",
			nativeQuery = true)
	List<OutboxEvent> lockNextPending(@Param("limit") int limit);

	Optional<OutboxEvent> findByEventId(UUID eventId);

	long countByPublishedAtIsNull();

	/** Date d'écriture du plus ancien événement pas encore publié, {@code null} si l'outbox est à jour. */
	@Query("select min(e.createdAt) from OutboxEvent e where e.publishedAt is null")
	Instant oldestPendingCreatedAt();

	/**
	 * Suppression de compte : événements dont la clé Kafka est l'id de la personne (accès IA, « Ma liste »), publiés
	 * ou non. Ceux en attente ne partiront jamais ; ceux déjà publiés ne restent dans Kafka que le temps de sa rétention.
	 */
	@Modifying
	@Query("delete from OutboxEvent e where e.messageKey = :messageKey")
	int deleteByMessageKey(@Param("messageKey") String messageKey);
}
