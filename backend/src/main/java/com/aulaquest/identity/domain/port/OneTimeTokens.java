package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.OneTimeToken;

public interface OneTimeTokens {

	OneTimeToken save(OneTimeToken token);

	/** Sin bloqueo: solo para saber de quién es. Lo que se decide con él se vuelve a mirar con la fila tomada. */
	Optional<OneTimeToken> findByTokenHash(String tokenHash);

	/** Pedir un enlace nuevo anula los anteriores. */
	int deleteByAccountIdAndPurpose(UUID accountId, OneTimeToken.Purpose purpose);

	int deleteExpiredBefore(Instant now);
}
