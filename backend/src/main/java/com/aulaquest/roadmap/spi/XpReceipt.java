package com.aulaquest.roadmap.spi;

import java.util.UUID;

/**
 * @param creditId el crédito guardado (el de antes, si es repetido)
 * @param totalXp la XP total del alumno en la cohorte después del crédito, la de desafíos más la acreditada
 * @param repeated si la referencia ya estaba acreditada con los mismos datos y no se sumó nada
 */
public record XpReceipt(UUID creditId, long totalXp, boolean repeated) {
}
