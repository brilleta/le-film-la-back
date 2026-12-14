package com.lefilmla.back.controller;

import com.lefilmla.back.daily.AdminDailyDay;
import com.lefilmla.back.daily.AdminDailyOverview;
import com.lefilmla.back.daily.DailyAdminService;
import com.lefilmla.back.daily.ForceMovieRequest;
import com.lefilmla.back.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Programme du film du jour (rôle ADMIN) : seules les dates futures peuvent changer. */
@RestController
@RequestMapping("/api/admin/daily")
public class AdminDailyController {

	private final DailyAdminService service;

	public AdminDailyController(DailyAdminService service) {
		this.service = service;
	}

	@GetMapping
	AdminDailyOverview overview() {
		return service.overview();
	}

	/** Impose un film à une date future (remplace le film tiré) ; 409 {@code DATE_LOCKED} pour aujourd'hui ou avant. */
	@PutMapping("/{date}")
	AdminDailyDay force(@AuthenticationPrincipal AuthenticatedUser admin,
			@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
			@Valid @RequestBody ForceMovieRequest request) {
		return service.force(date, request.tmdbId(), admin.id());
	}

	/** Rend une date future au tirage automatique : un nouveau film est tiré aussitôt. */
	@DeleteMapping("/{date}")
	AdminDailyDay resetToAuto(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return service.resetToAuto(date);
	}
}
