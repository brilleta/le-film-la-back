package com.lefilmla.back.controller;

import com.lefilmla.back.security.AuthenticatedUser;
import com.lefilmla.back.service.UserTitleService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Modération des reviews (rôle ADMIN, comme tout /api/admin/**). */
@RestController
@RequestMapping("/api/admin/reviews")
public class AdminReviewController {

	private final UserTitleService userTitleService;

	public AdminReviewController(UserTitleService userTitleService) {
		this.userTitleService = userTitleService;
	}

	/** {@code id} : identifiant de l'entrée, tel que renvoyé dans les avis de la communauté. */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeReview(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID id) {
		userTitleService.removeReview(admin, id);
	}
}
