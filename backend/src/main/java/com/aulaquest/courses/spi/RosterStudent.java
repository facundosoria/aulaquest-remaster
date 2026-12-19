package com.aulaquest.courses.spi;

import java.time.Instant;
import java.util.UUID;

/** Un alumno que cursa la cohorte: su cuenta, su nombre, el legajo con que se inscribió y cuándo. */
public record RosterStudent(UUID accountId, String firstNames, String lastNames, String studentNumber,
		Instant enrolledAt) {
}
