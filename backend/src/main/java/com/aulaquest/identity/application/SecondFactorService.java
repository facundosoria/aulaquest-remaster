package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.KeyedHasher;
import com.aulaquest.identity.domain.LoginChallenge;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.LoginChallenges;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El código que se manda por correo para terminar de entrar.
 *
 * <p>Todo lo que puede salir mal con un código (equivocado, vencido, ya usado, desafío que no
 * existe) se responde igual: a quien prueba códigos no se le dice qué falló.
 */
@Service
public class SecondFactorService {

	private final LoginChallenges challenges;
	private final RowLocks locks;
	private final CredentialLock credentials;
	private final Organizations organizations;
	private final Accounts accounts;
	private final AttemptGuard attempts;
	private final SessionIssuer sessionIssuer;
	private final MailSender mail;
	private final KeyedHasher hasher;
	private final Clock clock;
	private final TransactionTemplate write;

	public SecondFactorService(LoginChallenges challenges, RowLocks locks, CredentialLock credentials,
			Organizations organizations, Accounts accounts,
			AttemptGuard attempts, SessionIssuer sessionIssuer, MailSender mail, KeyedHasher hasher, Clock clock,
			PlatformTransactionManager transactions) {
		this.challenges = challenges;
		this.locks = locks;
		this.credentials = credentials;
		this.organizations = organizations;
		this.accounts = accounts;
		this.attempts = attempts;
		this.sessionIssuer = sessionIssuer;
		this.mail = mail;
		this.hasher = hasher;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
	}

	/** Abre el desafío de un login que ya pasó la clave, y manda el primer código. */
	ChallengeView challenge(Organization organization, Account account) {
		attempts.attempt(organization.id(), AttemptLimit.SECOND_FACTOR_CODE, account.email());
		String code = LoginChallenge.newCode();
		String compared = CredentialLock.fingerprintOf(account);
		LoginChallenge challenge = write.execute(tx -> {
			credentials.lockToSignIn(account.id(), compared);
			// Borrar el anterior puede esperar su fila (un verify o un resend en curso): el nuevo vence a los cinco
			// minutos de después de esperar.
			challenges.deleteByAccountId(account.id());
			return challenges.save(new LoginChallenge(organization.id(), account.id(), code, hasher, clock.instant())
					.boundTo(compared));
		});
		mail.send(IdentityMails.loginCode(account, code));
		return new ChallengeView(challenge.id(), ChallengeView.mask(account.email()), challenge.expiresAt());
	}

	/** Manda otro código para el mismo desafío. El anterior deja de servir. */
	public ChallengeView resend(UUID challengeId) {
		// Sin bloqueo: evita contar un intento por un desafío que ya no está abierto. Decide el de abajo.
		LoginChallenge pending = challenges.findById(challengeId)
				.filter(challenge -> challenge.isOpen(clock.instant()))
				.orElseThrow(SecondFactorService::invalidCode);

		return TenantScope.call(pending.organizationId(), () -> {
			// Una cuenta suspendida después de abrir el desafío ya no recibe códigos.
			Account account = accounts.findById(pending.accountId())
					.filter(candidate -> candidate.status().canSignIn())
					.orElseThrow(SecondFactorService::invalidCode);
			attempts.attempt(pending.organizationId(), AttemptLimit.SECOND_FACTOR_CODE, account.email());
			String code = LoginChallenge.newCode();
			// La hora, después de bloquear el desafío: si venció mientras el pedido esperaba la fila, no se renueva.
			Optional<LoginChallenge> renewed = write.execute(tx -> locks.lockLoginChallenge(challengeId)
					.flatMap(challenge -> {
						Instant now = clock.instant();
						if (!challenge.isOpen(now)) {
							return Optional.<LoginChallenge>empty();
						}
						challenge.renew(code, hasher, now);
						return Optional.of(challenge);
					}));
			LoginChallenge challenge = renewed.orElseThrow(SecondFactorService::invalidCode);
			mail.send(IdentityMails.loginCode(account, code));
			return new ChallengeView(challenge.id(), ChallengeView.mask(account.email()), challenge.expiresAt());
		});
	}

	/** Termina de entrar con el código del correo. */
	public IssuedSession verify(UUID challengeId, String typedCode) {
		LoginChallenge challenge = spend(challengeId, typedCode, Optional.empty());
		Optional<IssuedSession> session = TenantScope.call(challenge.organizationId(), () -> write.execute(tx -> {
			// Entre la clave y el código pueden haber suspendido la cuenta o la organización. La cuenta se toma: una
			// suspensión a la vez espera y cierra esta sesión, o se la ve y no se abre.
			Optional<Organization> organization = organizations.findById(challenge.organizationId())
					.filter(Organization::isActive);
			// Si la clave ya no es la del desafío, quien pide se entera como quien escribe una clave incorrecta.
			Account account = credentials.lock(challenge.accountId(), challenge.passwordFingerprint())
					.orElseThrow(CredentialLock::wrongCredentials);
			return organization.isEmpty() || !account.status().canSignIn()
					? Optional.<IssuedSession>empty()
					: Optional.of(sessionIssuer.open(organization.get(), account));
		}));
		return session.orElseThrow(SecondFactorService::invalidCode);
	}

	/**
	 * Gasta el código de un desafío de esa cuenta sin abrir ninguna sesión: es la prueba de que quien pide algo
	 * delicado sigue teniendo su buzón. El desafío sale del mismo login.
	 */
	void redeem(UUID accountId, UUID challengeId, String typedCode) {
		spend(challengeId, typedCode, Optional.of(accountId));
	}

	/** @param owner si viene, el desafío tiene que ser de esa cuenta */
	private LoginChallenge spend(UUID challengeId, String typedCode, Optional<UUID> owner) {
		String code = LoginChallenge.tidy(typedCode).orElseThrow(SecondFactorService::invalidCode);
		if (challengeId == null) {
			throw invalidCode();
		}
		// El error anotado tiene que quedar guardado, así que la excepción se lanza después del commit. La hora,
		// después de bloquear el desafío: un código que vence mientras el pedido espera la fila ya no sirve.
		Optional<Attempt> attempt = write.execute(tx -> locks.lockLoginChallenge(challengeId)
				.filter(challenge -> owner.map(challenge.accountId()::equals).orElse(true))
				.flatMap(challenge -> {
					Instant now = clock.instant();
					return challenge.isOpen(now)
							? Optional.of(new Attempt(challenge, challenge.redeem(code, hasher, now)))
							: Optional.<Attempt>empty();
				}));
		Attempt tried = attempt.orElseThrow(SecondFactorService::invalidCode);
		LoginChallenge challenge = tried.challenge();
		String accountKey = challenge.accountId().toString();
		if (!tried.accepted()) {
			if (attempts.exceeded(challenge.organizationId(), AttemptLimit.SECOND_FACTOR_FAILURE, accountKey)) {
				write.executeWithoutResult(tx -> locks.lockLoginChallenge(challengeId).ifPresent(LoginChallenge::exhaust));
			}
			throw invalidCode();
		}
		attempts.succeeded(challenge.organizationId(), AttemptLimit.SECOND_FACTOR_FAILURE, accountKey);
		return challenge;
	}

	private record Attempt(LoginChallenge challenge, boolean accepted) {
	}

	private static ProblemException invalidCode() {
		return new ProblemException(ProblemType.INVALID_CODE, "El código no es correcto o ya venció.");
	}
}
