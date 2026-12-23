package com.aulaquest.identity.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AttemptCounter;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.LoginChallenge;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.RefreshToken;
import com.aulaquest.identity.domain.Session;
import com.aulaquest.identity.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio y después relee la fila: si ya estaba cargada en la transacción,
 * Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y {@code refresh} la pisa con
 * lo que hay en la base. Como {@code economy.AccountLocking} y {@code challenges.ChallengeRowLocking}. La cuenta,
 * que tiene versión, se bloquea en el mismo {@code refresh}.
 */
@Component
class IdentityRowLocking implements RowLocks {

	private final AttemptCounterRepository counters;
	private final OneTimeTokenRepository oneTimeTokens;
	private final LoginChallengeRepository challenges;
	private final SessionRepository sessions;
	private final RefreshTokenRepository refreshTokens;
	private final EntityManager entityManager;

	IdentityRowLocking(AttemptCounterRepository counters, OneTimeTokenRepository oneTimeTokens,
			LoginChallengeRepository challenges, SessionRepository sessions, RefreshTokenRepository refreshTokens,
			EntityManager entityManager) {
		this.counters = counters;
		this.oneTimeTokens = oneTimeTokens;
		this.challenges = challenges;
		this.sessions = sessions;
		this.refreshTokens = refreshTokens;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<AttemptCounter> lockCounter(UUID organizationId, AttemptLimit bucket, String keyHash) {
		return counters.findForUpdate(organizationId, bucket, keyHash).map(this::reread);
	}

	@Override
	public Optional<Organization> lockOrganization(UUID id) {
		// Como lockAccount: tiene versión. El bloqueo de PostgreSQL es FOR NO KEY UPDATE, que no frena a quien
		// inserta filas de la organización.
		Optional<Organization> found = Optional.ofNullable(entityManager.find(Organization.class, id));
		found.ifPresent(organization -> entityManager.refresh(organization, LockModeType.PESSIMISTIC_WRITE));
		return found;
	}

	@Override
	public Optional<Account> lockAccount(UUID id) {
		// Sin consulta con bloqueo: sobre una cuenta ya cargada que otro cambió, Hibernate compara la versión y falla
		// antes de poder releerla. find filtra por organización y refresh bloquea y trae lo que hay en la base.
		Optional<Account> found = Optional.ofNullable(entityManager.find(Account.class, id));
		try {
			found.ifPresent(account -> entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE));
		} catch (EntityNotFoundException e) {
			// La borraron mientras se esperaba la fila: es lo mismo que no haberla encontrado.
			return Optional.empty();
		}
		return found;
	}

	@Override
	public Optional<OneTimeToken> lockOneTimeToken(String tokenHash) {
		return oneTimeTokens.findForUpdate(tokenHash).map(this::reread);
	}

	@Override
	public Optional<LoginChallenge> lockLoginChallenge(UUID id) {
		return challenges.findForUpdate(id).map(this::reread);
	}

	@Override
	public Optional<Session> lockSession(UUID id) {
		return sessions.findForUpdateById(id).map(this::reread);
	}

	@Override
	public List<Session> lockOpenSessionsOf(UUID accountId) {
		return sessions.findForUpdateOpenByAccountId(accountId).stream().map(this::reread).toList();
	}

	@Override
	public Optional<RefreshToken> lockRefreshToken(UUID id) {
		return refreshTokens.findForUpdateById(id).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
