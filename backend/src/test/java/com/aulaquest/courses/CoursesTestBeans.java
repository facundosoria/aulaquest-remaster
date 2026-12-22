package com.aulaquest.courses;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Los beans de prueba de {@code courses}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class CoursesTestBeans {

	/**
	 * Registra los eventos de {@code courses} que llegan después del commit, como los recibiría otro
	 * módulo.
	 */
	@Bean
	CohortesIT.Oyente oyenteDeCursos() {
		return new CohortesIT.Oyente();
	}

	/**
	 * Una condición de archivo de {@code courses} como la que sumaría otro módulo; frena solo las
	 * cohortes que {@code ArchivoIT} le marca.
	 */
	@Bean
	ArchivoIT.Bloqueo bloqueoDeArchivo() {
		return new ArchivoIT.Bloqueo();
	}
}
