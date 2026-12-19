package com.aulaquest.reporting.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Las fechas de las entities de reporting. */
final class Instants {

	private Instants() {
	}

	/** La base guarda microsegundos: así lo que queda en memoria es lo mismo que se lee después. */
	static Instant micros(Instant instant) {
		return Objects.requireNonNull(instant).truncatedTo(ChronoUnit.MICROS);
	}
}
