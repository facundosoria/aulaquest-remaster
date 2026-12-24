package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.aulaquest.administration.spi.ParameterKeys;
import com.aulaquest.administration.spi.Parameters;
import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountChange;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.InvitationPolicy;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.PasswordPolicy;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.identity.domain.port.AccountChanges;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.LoginChallenges;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.domain.port.Sessions;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Devolverle el acceso a un administrador que perdió su correo. El código lo emite solo el comando del servidor
 * ({@link #issue}); quien lo recibe elige con él un correo y una clave nuevos ({@link #redeem}). Como en el sistema
 * viejo: dura 15 minutos, sirve una vez, uno nuevo anula el anterior y solo vale para un administrador activo.
 */
@Service
public class AdminRecoveryService {

	private static final String CLOSED_BY_RECOVERY = "ACCESS_RECOVERED";

	/** El código en claro: solo se muestra en la salida del comando. */
	public record Issued(String code, String email, Instant expiresAt) {

		@Override
		public String toString() {
			return "Issued[reservado]";
		}
	}

	private final Organizations organizations;
	private final Accounts accounts;
	private final OneTimeTokens tokens;
	private final Sessions sessions;
	private final LoginChallenges challenges;
	private final RowLocks locks;
	private final AccountChanges changes;
	private final PasswordHasher passwordHasher;
	private final Parameters parameters;
	private final AttemptGuard attempts;
	private final MailSender mail;
	private final Clock clock;
	private final TransactionTemplate write;

	public AdminRecoveryService(Organizations organizations, Accounts accounts, OneTimeTokens tokens,
			Sessions sessions, LoginChallenges challenges, RowLocks locks, AccountChanges changes,
			PasswordHasher passwordHasher, Parameters parameters, AttemptGuard attempts, MailSender mail, Clock clock,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.tokens = tokens;
		this.sessions = sessions;
		this.challenges = challenges;
		this.locks = locks;
		this.changes = changes;
		this.passwordHasher = passwordHasher;
		this.parameters = parameters;
		this.attempts = attempts;
		this.mail = mail;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
	}

	/** @param email el correo que la cuenta tiene hoy */
	public Issued issue(String slug, String email) {
		Organization organization = organizations.findBySlug(lowercase(slug)).filter(Organization::isActive)
				.orElseThrow(() -> conflict("No hay una organización activa con ese nombre corto."));
		return TenantScope.call(organization.id(), () -> write.execute(tx -> {
			Account account = accounts.findByEmailAndDeactivatedAtIsNull(lowercase(email))
					.flatMap(found -> locks.lockAccount(found.id()))
					.filter(AdminRecoveryService::isActiveAdmin)
					.orElseThrow(() -> conflict("Ese correo no es de un administrador activo de la organización."));
			tokens.deleteByAccountIdAndPurpose(account.id(), OneTimeToken.Purpose.ADMIN_RECOVERY);
			String code = SecretToken.newValue();
			Instant now = clock.instant();
			tokens.save(new OneTimeToken(organization.id(), account.id(), OneTimeToken.Purpose.ADMIN_RECOVERY, code, now));
			changes.save(new AccountChange(null, account.id(), AccountChange.Action.ACCESS_RECOVERY_ISSUED, null, null,
					now));
			return new Issued(code, account.email(), now.plus(OneTimeToken.Purpose.ADMIN_RECOVERY.ttl()));
		}));
	}

	/**
	 * Cambia el correo y la clave con el código. Lo que se rechaza por la clave o por el correo no lo gasta. Se decide
	 * con la cuenta y el código tomados y con la hora de después.
	 */
	public void redeem(String code, String newEmail, String password) {
		PasswordPolicy.problemWith(password).ifPresent(problem -> {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, problem);
		});
		String email = Account.normalizeEmail(newEmail);
		String tokenHash = SecretToken.hash(code == null ? "" : code);
		// Sin bloquear: hace falta la organización, y no gastar BCrypt en un código que no sirve.
		OneTimeToken presented = tokens.findByTokenHash(tokenHash).filter(token -> opens(token, clock.instant()))
				.orElseThrow(AdminRecoveryService::invalidCode);
		String newHash = passwordHasher.hash(password);

		TenantScope.run(presented.organizationId(), () -> write.executeWithoutResult(tx -> {
			Account account = locks.lockAccount(presented.accountId()).orElseThrow(AdminRecoveryService::invalidCode);
			OneTimeToken token = locks.lockOneTimeToken(tokenHash).orElseThrow(AdminRecoveryService::invalidCode);
			Instant now = clock.instant();
			if (!opens(token, now) || !isActiveAdmin(account)) {
				throw invalidCode();
			}
			requireFree(email, account.id());
			token.use(now);
			String previous = account.email();
			account.recoverAccess(email, newHash);
			save(account);
			for (OneTimeToken.Purpose other : List.of(OneTimeToken.Purpose.PASSWORD_RESET,
					OneTimeToken.Purpose.ACTIVATION)) {
				tokens.deleteByAccountIdAndPurpose(account.id(), other);
			}
			challenges.deleteByAccountId(account.id());
			locks.lockOpenSessionsOf(account.id());
			sessions.revokeAllOf(account.id(), clock.instant(), CLOSED_BY_RECOVERY);
			changes.save(new AccountChange(null, account.id(), AccountChange.Action.ACCESS_RECOVERY_USED, previous,
					account.email(), clock.instant()));
			// Dentro de la transacción: quedan en la bandeja de salida junto con el cambio, o no queda ninguno.
			notices(account, previous).forEach(mail::send);
		}));
		// Los intentos fallidos de antes no le cierran la puerta recién recuperada.
		attempts.succeeded(presented.organizationId(), AttemptLimit.LOGIN, email);
		attempts.succeeded(presented.organizationId(), AttemptLimit.SECOND_FACTOR_FAILURE,
				presented.accountId().toString());
	}

	/** Al correo anterior, al nuevo y a los demás administradores activos: si no corresponde, alguien se entera. */
	private List<Mail> notices(Account recovered, String previousEmail) {
		List<Mail> notices = new java.util.ArrayList<>();
		notices.add(IdentityMails.accessRecovered(recovered.email(), recovered));
		if (!previousEmail.equals(recovered.email())) {
			notices.add(IdentityMails.accessRecovered(previousEmail, recovered));
		}
		accounts.findByRoleAndDeactivatedAtIsNullOrderById(Role.ADMIN).stream()
				.filter(other -> !other.id().equals(recovered.id()) && other.status() == AccountStatus.ACTIVE)
				.forEach(other -> notices.add(IdentityMails.accessRecovered(other.email(), recovered)));
		return notices;
	}

	private void requireFree(String email, UUID accountId) {
		accounts.findByEmailAndDeactivatedAtIsNull(email).filter(other -> !other.id().equals(accountId))
				.ifPresent(other -> {
					throw conflict("Ya existe una cuenta con ese email.");
				});
		if (!InvitationPolicy.isAllowedDomain(parameters.effective(ParameterKeys.EMAIL_DOMAINS, List.class), email)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El correo no es de un dominio permitido por la organización.");
		}
	}

	/** El índice único decide si otro toma el mismo correo a la vez. */
	private void save(Account account) {
		try {
			accounts.saveAndFlush(account);
		} catch (DataIntegrityViolationException e) {
			if (e.getCause() instanceof ConstraintViolationException violation
					&& "identity_account_email_key".equals(violation.getConstraintName())) {
				throw conflict("Ya existe una cuenta con ese email.");
			}
			throw e;
		}
	}

	private boolean opens(OneTimeToken token, Instant now) {
		return token.isUsable(OneTimeToken.Purpose.ADMIN_RECOVERY, now)
				&& organizations.findById(token.organizationId()).filter(Organization::isActive).isPresent();
	}

	private static boolean isActiveAdmin(Account account) {
		return account.role() == Role.ADMIN && account.status() == AccountStatus.ACTIVE;
	}

	private static String lowercase(String value) {
		return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
	}

	private static ProblemException conflict(String detail) {
		return new ProblemException(ProblemType.CONFLICT, detail);
	}

	private static ProblemException invalidCode() {
		return new ProblemException(ProblemType.INVALID_LINK, "El código ya se usó o venció. Pedí uno nuevo.");
	}
}
