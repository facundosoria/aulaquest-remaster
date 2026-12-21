package com.aulaquest.economy.spi;

import java.util.UUID;

/** La vida que devuelve aprobar un intento de recuperación ({@link ChallengeStakes#recoverLife}). */
public record LifeRecovery(UUID cohortId, UUID studentId, UUID attemptId) {
}
