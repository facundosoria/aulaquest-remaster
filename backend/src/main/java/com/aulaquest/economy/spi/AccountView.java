package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Lo que otro módulo ve de una cuenta.
 *
 * @param lives las vidas, también las que están en juego
 * @param reservedLives las que están en juego en un intento: las disponibles son {@code lives - reservedLives}
 * @param maxLives el máximo de {@code PAR-12} de la organización, ahora
 * @param open si admite movimientos (no está cerrada por retiro ni por archivo)
 */
public record AccountView(UUID cohortId, UUID studentId, BigDecimal balance, int lives, int reservedLives,
		int maxLives, boolean open) {
}
