package com.aulaquest.platform.infrastructure.time;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** La hora se pide siempre a este reloj, nunca a {@code Instant.now()}: así una regla con tiempo se puede probar. */
@Configuration
public class ClockConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}
}
