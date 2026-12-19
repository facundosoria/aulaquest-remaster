package com.aulaquest.theoretical.infrastructure;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** El azar del sorteo y de las mezclas de cada intento, como bean: un test de sorteo fija su semilla. */
@Configuration(proxyBeanMethods = false)
class TheoreticalConfiguration {

	static final String RANDOM = "theoreticalRandom";

	@Bean(RANDOM)
	RandomGenerator theoreticalRandom() {
		return new SecureRandom();
	}
}
