package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.PasswordPolicy;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.domain.port.Sessions;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recuperar una clave olvidada y cambiar la propia. En los dos casos, al cambiar la clave se cierran
 * todas las sesiones de la cuenta y se le avisa por correo: si no fue ella, se entera.
 */
@Service
public class PasswordService {

	private static final String CLOSED_BY_PASSWORD_CHANGE = "PASSWORD_CHANGED";

	private final Organizations organizations;
	private final Accounts accounts;
	private final Sessions sessions;
	private final OneTimeTokens tokens;
	private final RowLocks locks;
	private final PasswordHasher passwordHasher;
	private final AttemptGuard attempts;
	private final InvitationService invitations;
	private final MailSender mail;
	private final IdentitySettings settings;
	private final Clock clock;
	private final TransactionTemplate write;

	public PasswordService(Organizations organizations, Accounts accounts, Sessions sessions, OneTimeTokens tokens,
			RowLocks locks, PasswordHasher passwordHasher, AttemptGuard attempts,
			InvitationService invitations, MailSender mail, IdentitySettings settings, Clock clock, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.sessions = sessions;
		this.tokens = tokens;
		this.locks = locks;
		this.passwordHasher = passwordHasher;
		this.attempts = attempts;
		this.invitations = invitations;
		this.mail = mail;
		this.settings = settings;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
	}

	/**
	 * Manda el enlace para elegir una clave nueva, si el email tiene cuenta; a una cuenta pendiente, su invitación de
	 * nuevo. No devuelve nada: quien
	 * llama no tiene que poder saber si la cuenta existe.
	 */
	public void requestReset(String organizationSlug, String email) {
		Organization organization = organizations.findBySlug(lowercase(organizationSlug))
				.filter(Organization::isActive)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa organización."));
		// Se cuenta antes de buscar la cuenta: el límite vale igual para un email que no existe.
		attempts.attempt(organization.id(), AttemptLimit.PASSWORD_RESET, email);

		TenantScope.run(organization.id(), () -> {
			// La recibe también una cuenta suspendida: cambiar la clave no la habilita a entrar.
			Optional<Account> found = accounts.findByEmailAndDeactivatedAtIsNull(lowercase(email));
			if (found.isEmpty()) {
				return;
			}
			// Una cuenta pendiente todavía no tiene clave: solo se activa con su invitación.
			if (found.get().status() == AccountStatus.PENDING_EMAIL) {
				invitations.resendToOwner(organization, found.get().id());
				return;
			}
			Account account = found.get();
			Instant now = clock.instant();
			String token = SecretToken.newValue();
			write.executeWithoutResult(tx -> {
				tokens.deleteByAccountIdAndPurpose(account.id(), OneTimeToken.Purpose.PASSWORD_RESET);
				tokens.save(new OneTimeToken(organization.id(), account.id(), OneTimeToken.Purpose.PASSWORD_RESET,
						token, now));
			});
			// El enlace abre el front, no la API: un antivirus que visita los enlaces del correo no lo gasta.
			mail.send(IdentityMails.passwordReset(account,
					settings.frontUrl() + "/o/" + organization.slug() + "/reset?token=" + token));
		});
	}

	/** Cambia la clave con el token del enlace. */
	public void confirmReset(String token, String newPassword) {
		// Primero la clave: si no sirve, el enlace no se gasta y la persona prueba con otra.
		requireAcceptable(newPassword);
		String tokenHash = SecretToken.hash(token == null ? "" : token);

		// Hace falta saber la organización antes de abrir la transacción que toca la cuenta. En cada
		// transacción la hora se toma después de bloquear el token: un enlace que vence mientras el pedido
		// espera la fila, o mientras corre BCrypt, ya no sirve. Para cambiar la clave se toma primero la cuenta
		// y después el enlace, como al activar y al dar de baja: en otro orden se traban.
		OneTimeToken presented = write.execute(tx -> locks.lockOneTimeToken(tokenHash)
				.filter(candidate -> candidate.isUsable(OneTimeToken.Purpose.PASSWORD_RESET, clock.instant())))
				.orElseThrow(PasswordService::invalidLink);
		// BCrypt recién con un enlace válido, y fuera de la transacción: es lento a propósito.
		String newHash = passwordHasher.hash(newPassword);

		Optional<Account> changed = TenantScope.call(presented.organizationId(), () -> write.execute(tx ->
				locks.lockAccount(presented.accountId())
						.filter(account -> account.status() != AccountStatus.DEACTIVATED
								&& account.status() != AccountStatus.PENDING_EMAIL)
						.flatMap(account -> locks.lockOneTimeToken(tokenHash).flatMap(usable -> {
							Instant now = clock.instant();
							if (!usable.isUsable(OneTimeToken.Purpose.PASSWORD_RESET, now)) {
								return Optional.<Account>empty();
							}
							usable.use(now);
							return Optional.of(change(account, newHash));
						}))));
		mail.send(IdentityMails.passwordChanged(changed.orElseThrow(PasswordService::invalidLink)));
	}

	/** Cambia la clave propia, con sesión. También cierra la sesión con la que se hizo el pedido. */
	public void change(AuthenticatedUser user, String currentPassword, String newPassword) {
		Account current = accounts.findById(user.accountId())
				.orElseThrow(() -> new ProblemException(ProblemType.SESSION_CLOSED, "La sesión se cerró. Volvé a entrar."));
		if (!passwordHasher.matches(currentPassword, current.passwordHash())) {
			throw new ProblemException(ProblemType.INVALID_CREDENTIALS, "La contraseña actual no es correcta.");
		}
		if (newPassword != null && passwordHasher.matches(newPassword, current.passwordHash())) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"La contraseña nueva tiene que ser distinta de la actual.");
		}
		requireAcceptable(newPassword);
		String newHash = passwordHasher.hash(newPassword);

		Optional<Account> changed = write.execute(tx ->
				accounts.findById(user.accountId()).map(account -> change(account, newHash)));
		changed.ifPresent(account -> mail.send(IdentityMails.passwordChanged(account)));
	}

	/**
	 * Cambia la clave y cierra todas las sesiones de la cuenta. Las sesiones abiertas se bloquean antes de tomar
	 * la hora: si una renovación tiene una, se cierra con la hora de después de esperarla.
	 */
	private Account change(Account account, String newHash) {
		account.changePassword(newHash);
		locks.lockOpenSessionsOf(account.id());
		sessions.revokeAllOf(account.id(), clock.instant(), CLOSED_BY_PASSWORD_CHANGE);
		return account;
	}

	private static void requireAcceptable(String password) {
		PasswordPolicy.problemWith(password).ifPresent(problem -> {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, problem);
		});
	}

	private static String lowercase(String value) {
		return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
	}

	private static ProblemException invalidLink() {
		return new ProblemException(ProblemType.INVALID_LINK, "El enlace ya se usó o venció. Pedí uno nuevo.");
	}
}
