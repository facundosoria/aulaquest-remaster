package com.aulaquest.challenges.spi;

import java.util.UUID;

/**
 * Cómo le va a un alumno en un desafío, para otro módulo.
 *
 * @param xpAwarded la suma de la XP de sus intentos corregidos en ese desafío (0 si ninguno dio XP)
 */
public record StudentChallengeResult(UUID challengeId, ChallengeResultStatus status, int xpAwarded) {
}
