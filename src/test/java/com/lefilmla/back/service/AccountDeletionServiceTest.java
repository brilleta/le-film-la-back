package com.lefilmla.back.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lefilmla.back.entity.AiAccess;
import com.lefilmla.back.entity.Role;
import com.lefilmla.back.entity.User;
import com.lefilmla.back.events.history.AiAccessHistoryRepository;
import com.lefilmla.back.events.outbox.OutboxEventRepository;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.ForbiddenException;
import com.lefilmla.back.exception.UnauthenticatedException;
import com.lefilmla.back.repository.UserRepository;
import com.lefilmla.back.security.AuthenticatedUser;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AccountDeletionServiceTest {

	private final UserRepository users = mock(UserRepository.class);

	private final AiAccessHistoryRepository history = mock(AiAccessHistoryRepository.class);

	private final OutboxEventRepository outbox = mock(OutboxEventRepository.class);

	private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

	private final AccountDeletionService service = new AccountDeletionService(users, history, outbox, passwordEncoder);

	private final UUID id = UUID.randomUUID();

	private User user;

	@BeforeEach
	void setUp() {
		user = new User("alice@example.com", "alice", "hash");
		ReflectionTestUtils.setField(user, "id", id);
		when(users.findById(id)).thenReturn(Optional.of(user));
		when(passwordEncoder.matches("motdepasse", "hash")).thenReturn(true);
	}

	@Test
	void deletesHistoryOutboxEventsThenTheUser() {
		service.delete(principal(Role.USER), "motdepasse");

		InOrder order = inOrder(history, outbox, users);
		order.verify(history).deleteByUserId(id);
		order.verify(outbox).deleteByMessageKey(id.toString());
		order.verify(users).delete(user);
	}

	@Test
	void wrongPasswordDeletesNothing() {
		assertThatThrownBy(() -> service.delete(principal(Role.USER), "mauvais"))
			.isInstanceOf(ForbiddenException.class)
			.extracting("code").isEqualTo("INVALID_PASSWORD");
		verify(users, never()).delete(any(User.class));
		verify(history, never()).deleteByUserId(any());
	}

	@Test
	void passwordBeyondBcryptLimitIsRejectedWithoutComparing() {
		assertThatThrownBy(() -> service.delete(principal(Role.USER), "x".repeat(73)))
			.isInstanceOf(ForbiddenException.class);
		verify(passwordEncoder, never()).matches(any(), any());
	}

	@Test
	void lastAdminCannotDeleteItself() {
		user.promoteToAdmin();
		when(users.countByRole(Role.ADMIN)).thenReturn(1L);

		assertThatThrownBy(() -> service.delete(principal(Role.ADMIN), "motdepasse"))
			.isInstanceOf(ConflictException.class)
			.extracting("code").isEqualTo("LAST_ADMIN");
		verify(users, never()).delete(any(User.class));
	}

	@Test
	void adminCanLeaveWhenAnotherAdminRemains() {
		user.promoteToAdmin();
		when(users.countByRole(Role.ADMIN)).thenReturn(2L);

		service.delete(principal(Role.ADMIN), "motdepasse");

		verify(users).delete(user);
	}

	@Test
	void anonymousOrVanishedAccountIs401() {
		assertThatThrownBy(() -> service.delete(null, "motdepasse")).isInstanceOf(UnauthenticatedException.class);
		when(users.findById(id)).thenReturn(Optional.empty());
		assertThatThrownBy(() -> service.delete(principal(Role.USER), "motdepasse"))
			.isInstanceOf(UnauthenticatedException.class);
	}

	private AuthenticatedUser principal(Role role) {
		return new AuthenticatedUser(id, role, AiAccess.NONE);
	}
}
