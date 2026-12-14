package com.lefilmla.back.controller;

import com.lefilmla.back.daily.DailyDates;
import com.lefilmla.back.daily.DailyGameInfo;
import com.lefilmla.back.daily.DailyGameService;
import com.lefilmla.back.daily.DailyMovieRef;
import com.lefilmla.back.daily.GiveUpResponse;
import com.lefilmla.back.daily.GuessRequest;
import com.lefilmla.back.daily.GuessResponse;
import com.lefilmla.back.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.util.List;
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

	private final DailyGameService service;

	private final DailyDates dates;

	public DailyGameController(DailyGameService service, DailyDates dates) {
		this.service = service;
		this.dates = dates;
	}

	@GetMapping("/search")
	List<DailyMovieRef> search(@RequestParam(defaultValue = "") String q) {
		return service.search(q);
	}

	@GetMapping("/{date}")
	DailyGameInfo info(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date) {
		return service.info(dates.resolve(date, user));
	}

	@PostMapping("/{date}/guesses")
	GuessResponse guess(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date,
			@Valid @RequestBody GuessRequest request) {
		return service.guess(dates.resolve(date, user), request);
	}

	@PostMapping("/{date}/give-up")
	GiveUpResponse giveUp(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String date) {
		return service.giveUp(dates.resolve(date, user));
	}
}
