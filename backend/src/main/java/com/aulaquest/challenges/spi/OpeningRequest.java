package com.aulaquest.challenges.spi;

import java.time.Instant;
import java.util.UUID;

/**
 * Lo que {@code challenges} le pregunta a una condición al abrir un intento nuevo.
 *
 * @param at la hora de la apertura, tomada después de los bloqueos de {@code challenges}
 */
public record OpeningRequest(UUID challengeId, UUID cohortId, UUID studentId, Instant at) {
}
