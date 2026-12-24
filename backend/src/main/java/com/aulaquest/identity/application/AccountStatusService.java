package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountChange;
import com.aulaquest.identity.domain.AccountManagementPolicy;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.Role;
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
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Suspender, reactivar y dar de baja. No borra nada: inscripciones, intentos, vidas y monedas quedan como están, y
 * los otros módulos ven el estado de la cuenta por su {@code spi}.
 */
@Service
public class AccountStatusService {

	private static final String CLOSED_BY_SUSPENSION = "ACCOUNT_SUSPENDED";
	private static final String CLOSED_BY_DEACTIVATION = "ACCOUNT_DEACTIVATED";

	private final ManagedAccounts managed;
	private final Accounts accounts;
	private final Organizations organizations;
	private final Sessions sessions;
	private final OneTimeTokens tokens;
	private final LoginChallenges challenges;
	private final RowLocks locks;
	private final AccountChanges changes;
	private final PasswordHasher passwordHasher;
	private final CredentialLock credentials;
	private final AttemptGuard attempts;
	private final SecondFactorService secondFactor;
	private final IdentitySettings settings;
	private final Clock clock;
	private final TransactionTemplate write;

	public AccountStatusService(ManagedAccounts managed, Accounts accounts, Organizations organizations,
			Sessions sessions, OneTimeTokens tokens, LoginChallenges challenges, RowLocks locks, AccountChanges changes,
			PasswordHasher passwordHasher, CredentialLock credentials, AttemptGuard attempts, SecondFactorService secondFactor,
			IdentitySettings settings, Clock clock, PlatformTransactionManager transactions) {
		this.managed = managed;
		this.accounts = accounts;
		this.organizations = organizations;
		this.sessions = sessions;
		this.tokens = tokens;
		this.challenges = challenges;
		this.locks = locks;
		this.changes = changes;
		this.passwordHasher = passwordHasher;
		this.credentials = credentials;
		this.attempts = attempts;
		this.secondFactor = secondFactor;
		this.settings = settings;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
	}

	@Transactional
	public void suspend(AuthenticatedUser actor, UUID accountId) {
		Account account = managed.lock(actor, accountId);
		AccountStatus before = account.status();
		account.suspend();
		close(accountId, CLOSED_BY_SUSPENSION);
		record(actor, account, AccountChange.Action.SUSPENDED, before);
	}

	@Transactional
	public void reactivate(AuthenticatedUser actor, UUID accountId) {
		Account account = managed.lock(actor, accountId);
		AccountStatus before = account.status();
		account.reactivate();
		requireMayUndo(actor, accountId);
		record(actor, account, AccountChange.Action.REACTIVATED, before);
	}

	/**
	 * Como la baja del sistema viejo: pide el correo de la cuenta escrito a mano, la clave de quien la hace y, si la
	 * organización usa el segundo factor, un código nuevo. El código se gasta al final, después de todo lo que puede
	 * rechazar.
	 */
	public void deactivate(AuthenticatedUser actor, UUID accountId, String password, String email, UUID challengeId,
			String code) {
		Account target = managed.find(actor, accountId);
		requireCanLeave(target);
		if (!target.email().equalsIgnoreCase(email.strip().toLowerCase(Locale.ROOT))) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"Escribí el correo de la cuenta que vas a dar de baja.");
		}
		attempts.attempt(actor.organizationId(), AttemptLimit.REAUTHENTICATION, actor.accountId().toString());
		Account self = accounts.findById(actor.accountId()).orElseThrow();
		String compared = CredentialLock.fingerprintOf(self);
		if (!passwordHasher.matches(password, self.passwordHash())) {
			throw new ProblemException(ProblemType.INVALID_CREDENTIALS, "La contraseña actual no es correcta.");
		}
		attempts.succeeded(actor.organizationId(), AttemptLimit.REAUTHENTICATION, actor.accountId().toString());
		Organization organization = organizations.findById(actor.organizationId()).orElseThrow();
		if (organization.requiresEmailSecondFactor(settings.secondFactor().emailEnabled())) {
			secondFactor.redeem(actor.accountId(), challengeId, code);
		}

		write.executeWithoutResult(tx -> {
			Account account = managed.lock(actor, accountId);
			// Si quien da la baja cambió su clave mientras tanto, la que escribió ya no lo identifica.
			credentials.lock(actor.accountId(), compared).orElseThrow(() -> new ProblemException(
					ProblemType.INVALID_CREDENTIALS, "La contraseña actual no es correcta."));
			requireCanLeave(account);
			AccountStatus before = account.status();
			account.deactivate(clock.instant());
			for (OneTimeToken.Purpose purpose : OneTimeToken.Purpose.values()) {
				tokens.deleteByAccountIdAndPurpose(accountId, purpose);
			}
			close(accountId, CLOSED_BY_DEACTIVATION);
			record(actor, account, AccountChange.Action.DEACTIVATED, before);
		});
	}

	/** Quién suspendió sale de la constancia, con la cuenta ya tomada. */
	private void requireMayUndo(AuthenticatedUser actor, UUID accountId) {
		Role suspender = changes
				.findFirstByAccountIdAndActionOrderByCreatedAtDesc(accountId, AccountChange.Action.SUSPENDED)
				.map(AccountChange::actorId).flatMap(accounts::findById).map(Account::role).orElse(null);
		AccountManagementPolicy.requireMayReactivate(accounts.findById(actor.accountId()).orElseThrow().role(),
				suspender);
	}

	private static void requireCanLeave(Account account) {
		if (account.status() == AccountStatus.PENDING_EMAIL) {
			throw new ProblemException(ProblemType.CONFLICT, "La cuenta está sin activar: anulá su invitación.");
		}
		if (account.status() == AccountStatus.DEACTIVATED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cuenta ya está dada de baja.");
		}
	}

	/** Con la cuenta tomada. Las sesiones se bloquean antes de tomar la hora. */
	private void close(UUID accountId, String reason) {
		challenges.deleteByAccountId(accountId);
		// Un código de recuperación emitido antes no vuelve a servir al reactivar.
		tokens.deleteByAccountIdAndPurpose(accountId, OneTimeToken.Purpose.ADMIN_RECOVERY);
		locks.lockOpenSessionsOf(accountId);
		sessions.revokeAllOf(accountId, clock.instant(), reason);
	}

	private void record(AuthenticatedUser actor, Account account, AccountChange.Action action, AccountStatus before) {
		changes.save(new AccountChange(actor.accountId(), account.id(), action, before.name(), account.status().name(),
				clock.instant()));
	}
}
