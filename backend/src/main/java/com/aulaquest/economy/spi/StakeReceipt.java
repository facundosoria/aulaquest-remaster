package com.aulaquest.economy.spi;

import java.util.UUID;

/** @param repeated el intento ya tenía su reserva: es la misma */
public record StakeReceipt(UUID holdId, int lives, int reservedLives, boolean repeated) {
}
