package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.OneTimeToken;

public interface OneTimeTokens {

	OneTimeToken save(OneTimeToken token);

	/** Lo trae bloqueando la fila: el mismo enlace abierto dos veces a la vez se usa una sola. */
	Optional<OneTimeToken> findForUpdate(String tokenHash);

	/** Pedir un enlace nuevo anula los anteriores. */
	int deleteByAccountIdAndPurpose(UUID accountId, OneTimeToken.Purpose purpose);

	int deleteExpiredBefore(Instant now);
}
