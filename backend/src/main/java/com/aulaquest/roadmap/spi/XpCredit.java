package com.aulaquest.roadmap.spi;

import java.util.UUID;

/**
 * Un crédito de XP.
 *
 * @param referenceId lo que lo origina en el módulo que acredita (la orden del cofre): una vez por referencia
 * @param xp de 1 a 1.000.000
 */
public record XpCredit(UUID cohortId, UUID studentId, XpSource source, UUID referenceId, int xp) {
}
