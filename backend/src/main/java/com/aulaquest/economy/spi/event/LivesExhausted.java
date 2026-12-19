package com.aulaquest.economy.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Un asiento dejó al alumno sin vidas. Reservar la última no es agotarla. */
public record LivesExhausted(UUID organizationId, UUID cohortId, UUID studentId, UUID entryId, Instant occurredAt) {
}
