package com.lefilmla.back.controller;

import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.dto.UserTitleRequest;
import com.lefilmla.back.dto.UserTitleResponse;
import com.lefilmla.back.entity.UserTitleStatus;
import com.lefilmla.back.security.AuthenticatedUser;
import com.lefilmla.back.service.UserTitleService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** « Ma liste » de l'utilisateur connecté. */
@RestController
@RequestMapping("/api/me/titles")
public class UserTitleController {

	private final UserTitleService service;

	public UserTitleController(UserTitleService service) {
		this.service = service;
	}

	@GetMapping
	List<UserTitleResponse> list(@AuthenticationPrincipal AuthenticatedUser principal,
			@RequestParam(required = false) UserTitleStatus status) {
		return service.list(principal, status);
	}

	@GetMapping("/{type}/{id}")
	UserTitleResponse get(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable TitleType type,
			@PathVariable long id) {
		return service.get(principal, type, id);
	}

	@PutMapping("/{type}/{id}")
	UserTitleResponse save(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable TitleType type,
			@PathVariable long id, @Valid @RequestBody UserTitleRequest request) {
		return service.save(principal, type, id, request);
	}

	@DeleteMapping("/{type}/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void remove(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable TitleType type,
			@PathVariable long id) {
		service.remove(principal, type, id);
	}
}
