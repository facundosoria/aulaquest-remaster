package com.aulaquest.economy.spi;

import java.util.UUID;

/**
 * @param lifeEntryId el asiento {@code RECOVERY_CREDIT}, o {@code null} si el alumno ya estaba en el máximo
 * @param livesAfter las vidas que quedaron (con el asiento, o las que tenía si no sumó); repetido, las de la primera vez
 * @param recovered si sumó una vida (también cuando es repetido y la sumó la primera vez)
 * @param repeated si el intento ya había pasado por {@code recoverLife} (sumara o no) y esta vez no se movió nada
 */
public record RecoveryReceipt(UUID lifeEntryId, int livesAfter, boolean recovered, boolean repeated) {
}
