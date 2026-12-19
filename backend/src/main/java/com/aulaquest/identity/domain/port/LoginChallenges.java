package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.LoginChallenge;

public interface LoginChallenges {

	LoginChallenge save(LoginChallenge challenge);

	Optional<LoginChallenge> findById(UUID id);

	/** Lo trae bloqueando la fila: dos códigos probados a la vez cuentan como dos intentos. */
	Optional<LoginChallenge> findForUpdate(UUID id);

	/** Un login nuevo deja sin efecto los desafíos anteriores de la cuenta. */
	int deleteByAccountId(UUID accountId);

	int deleteExpiredBefore(Instant now);
}
