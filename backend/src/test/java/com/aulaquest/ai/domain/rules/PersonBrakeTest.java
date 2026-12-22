package com.aulaquest.ai.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

/** La memoria del freno está acotada; el resto de sus reglas se prueba en la puerta. */
class PersonBrakeTest {

	@Test
	void recuerda_hasta_el_tope_de_personas() {
		PersonBrake<Integer> brake = new PersonBrake<>(
				Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC), 1, Duration.ofMinutes(10), 2);

		brake.failed(1);
		brake.failed(2);
		brake.failed(3);

		assertThat(brake.blockedFor(1)).isEmpty();
		assertThat(brake.blockedFor(2)).isPresent();
		assertThat(brake.blockedFor(3)).isPresent();
	}
}
