package com.aulaquest.courses.spi;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Lo que otro módulo ve de una cohorte. {@code name} es el nombre visible o, si no tiene, el de la
 * materia.
 */
public record CohortSummary(UUID id, UUID courseBaseId, String name, CohortStatus status, LocalDate startDate,
		LocalDate endDate) {
}
