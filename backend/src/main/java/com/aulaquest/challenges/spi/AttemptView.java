package com.aulaquest.challenges.spi;

import java.time.Instant;
import java.util.UUID;

/**
 * Lo que otro módulo ve de un intento. {@code closedAt} y {@code passed} son {@code null} mientras está
 * abierto; {@code passed} también si se canceló; en uno anulado es
 * {@code false}. {@code gradingPending}: está abierto y en corrección (se entregó o
 * venció y el contenido todavía no tiene la nota); ya no se escribe en él.
 */
public record AttemptView(UUID attemptId, UUID challengeId, UUID cohortId, UUID studentId, AttemptStatus status,
		Instant closedAt, Boolean passed, boolean gradingPending) {
}
