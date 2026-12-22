package com.aulaquest.grading;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Los beans de prueba de {@code grading}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class GradingTestBeans {

	/**
	 * El {@code GradingSources} de prueba de {@code grading} ({@code requester} {@code prueba}), programable por
	 * referencia; anota también los {@code GradingFinished}.
	 */
	@Bean
	FuentesDePrueba fuentesDeCorreccion() {
		return new FuentesDePrueba();
	}
}
