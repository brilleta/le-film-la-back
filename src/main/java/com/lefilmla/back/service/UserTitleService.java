package com.lefilmla.back.service;

import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.dto.UserTitleRequest;
import com.lefilmla.back.dto.UserTitleResponse;
import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import com.lefilmla.back.events.titles.UserTitleEventPublisher;
import com.lefilmla.back.events.titles.UserTitleEventType;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.InvalidRequestException;
import com.lefilmla.back.exception.UnauthenticatedException;
import com.lefilmla.back.exception.UserTitleNotFoundException;
import com.lefilmla.back.repository.UserTitleRepository;
import com.lefilmla.back.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/** « Ma liste » : titres à voir ou vus, note et review optionnelles ; chaque changement part dans l'outbox. */
@Service
public class UserTitleService {

	private static final Logger log = LoggerFactory.getLogger(UserTitleService.class);

	static final int MAX_TITLE_LENGTH = 500;

	private final UserTitleRepository repository;

	private final MovieService movieService;

	private final UserTitleEventPublisher events;

	private final Clock clock;

	public UserTitleService(UserTitleRepository repository, MovieService movieService, UserTitleEventPublisher events,
			Clock clock) {
		this.repository = repository;
		this.movieService = movieService;
		this.events = events;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<UserTitleResponse> list(AuthenticatedUser principal, UserTitleStatus status) {
		UUID userId = userId(principal);
		List<UserTitle> entries = status == null ? repository.findByUserIdOrderByUpdatedAtDesc(userId)
				: repository.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, status);
		return entries.stream().map(UserTitleResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public UserTitleResponse get(AuthenticatedUser principal, TitleType type, long tmdbId) {
		return repository.findByUserIdAndMediaTypeAndTmdbId(userId(principal), type, tmdbId)
			.map(UserTitleResponse::from)
			.orElseThrow(UserTitleNotFoundException::new);
	}

	@Transactional
	public UserTitleResponse save(AuthenticatedUser principal, TitleType type, long tmdbId, UserTitleRequest request) {
		UUID userId = userId(principal);
		Integer halfStars = halfStars(request.rating());
		String review = request.review() == null || request.review().isBlank() ? null : request.review().strip();
		if (request.status() != UserTitleStatus.WATCHED && (halfStars != null || review != null)) {
			throw new InvalidRequestException("La note et la review sont réservées aux titres vus");
		}
		// Valide l'existence du titre (404 sinon) et fournit titre, affiche et date ; réponse en cache.
		JsonNode details = movieService.details(type, tmdbId);
		Instant now = clock.instant();

		Optional<UserTitle> existing = repository.findByUserIdAndMediaTypeAndTmdbId(userId, type, tmdbId);
		UserTitle entry = existing.orElseGet(() -> new UserTitle(userId, type, tmdbId, now));
		UserTitleStatus previousStatus = existing.map(UserTitle::getStatus).orElse(null);
		boolean changed = entry.apply(request.status(), halfStars, review, now);
		describe(entry, type, details);
		try {
			repository.saveAndFlush(entry);
		}
		catch (DataIntegrityViolationException ex) {
			// Deux ajouts simultanés du même titre (double clic, deux onglets) : la contrainte d'unicité tranche.
			throw new ConflictException("CONCURRENT_MODIFICATION", "Ce titre vient d'être modifié, rechargez puis réessayez");
		}
		if (existing.isEmpty()) {
			events.saved(UserTitleEventType.ADDED, entry, null, now);
		}
		else if (changed) {
			events.saved(UserTitleEventType.UPDATED, entry, previousStatus, now);
		}
		return UserTitleResponse.from(entry);
	}

	/** Idempotent : retirer un titre absent ne fait rien. */
	@Transactional
	public void remove(AuthenticatedUser principal, TitleType type, long tmdbId) {
		repository.findByUserIdAndMediaTypeAndTmdbId(userId(principal), type, tmdbId).ifPresent(entry -> {
			repository.delete(entry);
			events.removed(entry, clock.instant());
		});
	}

	/**
	 * Modération : retire la review d'une entrée (note et statut gardés). Idempotent si la review a déjà disparu ;
	 * 404 si l'entrée n'existe plus.
	 */
	@Transactional
	public void removeReview(AuthenticatedUser admin, UUID entryId) {
		UserTitle entry = repository.findById(entryId).orElseThrow(UserTitleNotFoundException::new);
		if (entry.getReview() == null) {
			return;
		}
		Instant now = clock.instant();
		entry.apply(entry.getStatus(), entry.getRatingHalfStars(), null, now);
		events.moderated(entry, userId(admin), now);
		log.info("Review {} supprimée par l'admin {}", entryId, admin.id());
	}

	/** 0,5 à 5 par pas de 0,5 → 1 à 10 demi-étoiles. */
	static Integer halfStars(Double rating) {
		if (rating == null) {
			return null;
		}
		double doubled = rating * 2;
		if (doubled != Math.rint(doubled) || doubled < 1 || doubled > 10) {
			throw new InvalidRequestException("La note doit aller de 0,5 à 5 par demi-étoile");
		}
		return (int) doubled;
	}

	private static void describe(UserTitle entry, TitleType type, JsonNode details) {
		boolean movie = type == TitleType.MOVIE;
		String title = details.path(movie ? "title" : "name").asString("");
		String date = details.path(movie ? "release_date" : "first_air_date").asString("");
		String poster = details.path("poster_path").asString("");
		entry.describe(title.length() > MAX_TITLE_LENGTH ? title.substring(0, MAX_TITLE_LENGTH) : title,
				poster.isBlank() ? null : poster, date.isBlank() ? null : date);
	}

	private static UUID userId(AuthenticatedUser principal) {
		if (principal == null) {
			throw new UnauthenticatedException();
		}
		return principal.id();
	}
}
