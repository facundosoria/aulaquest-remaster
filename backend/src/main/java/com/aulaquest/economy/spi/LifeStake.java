package com.aulaquest.economy.spi;

import java.util.UUID;

/** Poner una vida en juego en un intento. */
public record LifeStake(UUID cohortId, UUID studentId, UUID attemptId) {
}
