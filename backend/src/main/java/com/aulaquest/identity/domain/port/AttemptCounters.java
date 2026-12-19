package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.AttemptCounter;
import com.aulaquest.identity.domain.AttemptLimit;

public interface AttemptCounters {

	AttemptCounter save(AttemptCounter counter);

	/** Lo trae bloqueando la fila hasta el fin de la transacción: dos intentos a la vez se cuentan los dos. */
	Optional<AttemptCounter> findForUpdate(UUID organizationId, AttemptLimit bucket, String keyHash);

	/** Borra los que nadie toca desde {@code limit}. */
	int deleteUntouchedSince(Instant limit);
}
