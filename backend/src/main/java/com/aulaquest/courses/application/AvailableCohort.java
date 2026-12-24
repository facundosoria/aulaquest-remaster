package com.aulaquest.courses.application;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Una cohorte que espera al alumno porque está en su lista.
 *
 * @param invitationCode con el que confirma
 * @param studentNumber el legajo de la lista; {@code null} si no vino y lo tiene que escribir al confirmar
 */
public record AvailableCohort(UUID cohortId, String name, LocalDate startDate, LocalDate endDate,
		String invitationCode, String studentNumber) {
}
