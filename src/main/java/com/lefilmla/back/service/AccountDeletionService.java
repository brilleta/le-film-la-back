package com.lefilmla.back.service;

import com.lefilmla.back.entity.Role;
import com.lefilmla.back.entity.User;
import com.lefilmla.back.events.history.AiAccessHistoryRepository;
import com.lefilmla.back.events.outbox.OutboxEventRepository;
import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.ForbiddenException;
import com.lefilmla.back.exception.UnauthenticatedException;
import com.lefilmla.back.repository.UserRepository;
import com.lefilmla.back.security.AuthenticatedUser;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suppression de compte à la demande de la personne (droit à l'effacement, RGPD art. 17), en une transaction :
 * <ul>
 * <li>{@code users} : la ligne, et par cascade « Ma liste » (notes et avis compris) et les parties du film du jour ;
 * les références d'admin ({@code ai_access_decided_by}, {@code daily_movie.created_by}) passent à null</li>
 * <li>{@code ai_access_history} : pas de clé étrangère (audit), effacé explicitement</li>
 * <li>{@code outbox_events} : événements clés par son id, publiés ou non</li>
 * </ul>
 * Restent : les statistiques globales du jeu (anonymes), les messages déjà dans Kafka (rétention 7 jours) et les
 * sauvegardes (30 jours).
 */
@Service
public class AccountDeletionService {

	private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);

	private final UserRepository users;

	private final AiAccessHistoryRepository aiAccessHistory;

	private final OutboxEventRepository outbox;

	private final PasswordEncoder passwordEncoder;

	public AccountDeletionService(UserRepository users, AiAccessHistoryRepository aiAccessHistory,
			OutboxEventRepository outbox, PasswordEncoder passwordEncoder) {
		this.users = users;
		this.aiAccessHistory = aiAccessHistory;
		this.outbox = outbox;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public void delete(AuthenticatedUser principal, String password) {
		if (principal == null) {
			throw new UnauthenticatedException();
		}
		User user = users.findById(principal.id()).orElseThrow(UnauthenticatedException::new);
		// Même limite que l'inscription : au-delà de 72 octets, BCrypt refuse de comparer
		boolean tooLong = password.getBytes(StandardCharsets.UTF_8).length > AuthService.BCRYPT_MAX_BYTES;
		if (tooLong || !passwordEncoder.matches(password, user.getPasswordHash())) {
			// 403 et pas 401 : la session reste valide, le front ne doit pas déconnecter
			throw new ForbiddenException("INVALID_PASSWORD", "Mot de passe incorrect");
		}
		if (user.getRole() == Role.ADMIN && users.countByRole(Role.ADMIN) == 1) {
			throw new ConflictException("LAST_ADMIN",
					"Seul administrateur du site : nommez un autre administrateur avant de supprimer ce compte");
		}
		int history = aiAccessHistory.deleteByUserId(user.getId());
		int events = outbox.deleteByMessageKey(user.getId().toString());
		users.delete(user);
		log.info("Compte {} supprimé à la demande de son propriétaire ({} entrées d'historique IA, {} événements d'outbox)",
				user.getId(), history, events);
	}
}
