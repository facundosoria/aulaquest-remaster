package com.aulaquest.grading.spi;

import java.util.UUID;

/** @param repeated la misma clave con los mismos datos ya estaba encolada: es el mismo trabajo, no uno nuevo */
public record GradingTicket(UUID jobId, boolean repeated) {
}
