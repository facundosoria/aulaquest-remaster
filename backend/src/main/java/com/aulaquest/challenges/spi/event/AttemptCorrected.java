package com.aulaquest.challenges.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * La nota de un intento ya corregido cambió. No es otro {@link AttemptGraded}, que se cuenta una vez por intento.
 *
 * @param revisionId el identificador del pedido que la cambió; uno por cambio
 * @param annulled si lo que hizo fue anular el intento
 */
public record AttemptCorrected(UUID organizationId, UUID attemptId, UUID revisionId, UUID cohortId, UUID challengeId,
		UUID studentId, boolean annulled, Instant occurredAt) {
}
