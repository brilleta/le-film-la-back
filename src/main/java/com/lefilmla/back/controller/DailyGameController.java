package com.lefilmla.back.controller;

import com.lefilmla.back.daily.ArchivePage;
import com.lefilmla.back.daily.DailyDates;
import com.lefilmla.back.daily.DailyGameInfo;
import com.lefilmla.back.daily.DailyGameService;
import com.lefilmla.back.daily.DailyGlobalStats;
import com.lefilmla.back.daily.DailyMovieRef;
import com.lefilmla.back.daily.GameState;
import com.lefilmla.back.daily.GiveUpResponse;
import com.lefilmla.back.daily.GuessRequest;
import com.lefilmla.back.daily.GuessResponse;
import com.lefilmla.back.daily.Hints;
import com.lefilmla.back.daily.ImportRequest;
import com.lefilmla.back.daily.Joker;
import com.lefilmla.back.daily.JokerRequest;
import com.lefilmla.back.daily.PlayerArchiveService;
import com.lefilmla.back.daily.PlayerStats;
import com.lefilmla.back.daily.PlayerStatsService;
import com.lefilmla.back.exception.UnauthenticatedException;
import com.lefilmla.back.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Jeu « Le film du jour ». {@code {date}} : {@code today} ou {@code AAAA-MM-JJ}, contrôlée par {@link DailyDates}. */
@RestController
@RequestMapping("/api/daily")
public class DailyGameController {

	private static final int MAX_ATTEMPTS = 10_000;

	private final DailyGameService service;

	private final DailyDates dates;

	private final PlayerStatsService playerStats;

	private final PlayerArchiveService archives;

	public DailyGameController(DailyGameService service, DailyDates dates, PlayerStatsService playerStats,
			PlayerArchiveService archives) {
		this.service = service;
		this.dates = dates;
		this.playerStats = playerStats;
		this.archives = archives;
	}

	@GetMapping("/search")
	List<DailyMovieRef> search(@RequestParam(defaultValue = "") String q) {
		return service.search(q);
	}

	/** {@code attempts} et {@code jokers} : essais faits et jokers pris par un joueur anonyme, pour ses indices. */
	@GetMapping("/{date}")
	DailyGameInfo info(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date,
			@RequestParam(defaultValue = "0") @Min(0) @Max(MAX_ATTEMPTS) int attempts,
			@RequestParam(required = false) @Size(max = 20) List<Joker> jokers) {
		return service.info(dates.resolve(date, user), user, attempts, jokers);
	}

	/** Prend un joker ; renvoie les indices à jour. */
	@PostMapping("/{date}/jokers")
	Hints useJoker(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date,
			@Valid @RequestBody JokerRequest request) {
		return service.useJoker(dates.resolve(date, user), user, request);
	}

	/** Image d'un joker (PNG) ; mise en cache par le navigateur seulement, le temps de la journée. */
	@GetMapping(value = "/{date}/hints/images/{joker}", produces = MediaType.IMAGE_PNG_VALUE)
	ResponseEntity<byte[]> jokerImage(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date,
			@PathVariable Joker joker, @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_ATTEMPTS) int attempts) {
		byte[] png = service.jokerImage(dates.resolve(date, user), user, joker, attempts);
		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
			.contentType(MediaType.IMAGE_PNG)
			.body(png);
	}

	@PostMapping("/{date}/guesses")
	GuessResponse guess(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date,
			@Valid @RequestBody GuessRequest request) {
		return service.guess(dates.resolve(date, user), user, request);
	}

	@PostMapping("/{date}/give-up")
	GiveUpResponse giveUp(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date,
			@RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int attempts) {
		return service.giveUp(dates.resolve(date, user), user, attempts);
	}

	/** Statistiques globales du jour, une fois la partie terminée. */
	@GetMapping("/{date}/stats")
	DailyGlobalStats globalStats(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date) {
		return service.globalStats(dates.resolve(date, user), user);
	}

	/** Rattache la partie anonyme du jour au compte (proposé à la connexion). */
	@PostMapping("/{date}/import")
	GameState importGame(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date,
			@Valid @RequestBody ImportRequest request) {
		if (user == null) {
			throw new UnauthenticatedException();
		}
		return service.importGame(dates.resolve(date, user), user, request);
	}

	/** Jours de jeu passés et état de ses parties, du plus récent au plus ancien. */
	@GetMapping("/me/games")
	ArchivePage myGames(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return archives.days(user.id(), from, to);
	}

	@GetMapping("/me/stats")
	PlayerStats myStats(@AuthenticationPrincipal AuthenticatedUser user) {
		return playerStats.stats(user.id());
	}
}
