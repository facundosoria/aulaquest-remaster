package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un ítem que el alumno compró. Lleva lo que hace falta para usarlo después.
 *
 * @param orderId la orden: una orden crea un ítem, una sola vez
 * @param name de 1 a 50 caracteres
 * @param uses de 1 a 99, o {@code null} si dura un tiempo
 * @param durationMinutes de 1 a 20.160, o {@code null} si tiene usos
 * @param multiplier de 1,10 a 10,00 en un multiplicador; {@code null} en un escudo
 * @param consumptionRule {@code null} si no aplica
 */
public record ItemDelivery(UUID cohortId, UUID studentId, UUID orderId, ItemKind kind, String name, Integer uses,
		Integer durationMinutes, BigDecimal multiplier, ChallengeScope scope, boolean usableInExams,
		ConsumptionRule consumptionRule) {
}
