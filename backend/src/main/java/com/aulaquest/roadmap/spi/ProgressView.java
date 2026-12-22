package com.aulaquest.roadmap.spi;

import java.util.UUID;

/**
 * @param challengeXp la XP de sus intentos en los desafíos de la cohorte (la que cuenta para las reglas)
 * @param creditedXp la que le acreditaron otros módulos por {@link XpCredits} (suma al nivel, no a las reglas)
 * @param totalXp las dos juntas
 * @param level su nivel en la curva {@code PAR-09} de la organización, con {@code totalXp}
 */
public record ProgressView(UUID cohortId, UUID studentId, long challengeXp, long creditedXp, long totalXp, int level) {
}
