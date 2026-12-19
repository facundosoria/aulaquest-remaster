package com.aulaquest.reporting.application;

import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.reporting.domain.risk.StudentProgress;

/** Un alumno que cursa la cohorte y lo que hizo en ella (todo en cero si todavía nada). */
public record StudentLine(RosterStudent student, StudentProgress progress) {
}
