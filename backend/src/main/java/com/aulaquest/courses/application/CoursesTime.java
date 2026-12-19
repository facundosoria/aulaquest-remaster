package com.aulaquest.courses.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import com.aulaquest.administration.spi.OrganizationSettings;
import org.springframework.stereotype.Component;

/** La hora y el día para este módulo. */
@Component
class CoursesTime {

	private final Clock clock;
	private final OrganizationSettings settings;

	CoursesTime(Clock clock, OrganizationSettings settings) {
		this.clock = clock;
		this.settings = settings;
	}

	/** En microsegundos, que es lo que guarda PostgreSQL: la respuesta dice lo mismo que la base. */
	Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	/**
	 * El día de hoy en la zona de la organización del hilo ({@code SYS-02}), no el del servidor: a las
	 * 22 de Córdoba en UTC ya es mañana.
	 */
	LocalDate today() {
		return LocalDate.ofInstant(clock.instant(), ZoneId.of(settings.current().timeZone()));
	}
}
