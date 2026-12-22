package com.aulaquest.ai.domain.port;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.aulaquest.ai.domain.QuotaCounter;

/**
 * Los contadores del día de la organización del hilo, <b>bloqueados</b> ({@code SELECT … FOR UPDATE}) hasta el
 * final de la transacción y leídos de la base después de tener el bloqueo. Sin transacción abierta lanza.
 *
 * <p>Si el contador no existe se crea. Si dos lo crean a la vez, el que pierde recibe la violación de
 * {@code ai_quota_counter_key} ({@code DataIntegrityViolationException}): su transacción quedó inservible y tiene
 * que empezar otra, que lo encuentra.
 *
 * <p>Orden de los bloqueos, siempre: el de la organización y después el del usuario.
 */
public interface QuotaCounters {

	QuotaCounter lockOrganization(LocalDate day, Instant now);

	QuotaCounter lockUser(LocalDate day, UUID accountId, Instant now);
}
