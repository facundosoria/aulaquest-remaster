package com.aulaquest.economy;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Los beans de prueba de {@code economy}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class EconomyTestBeans {

	/** Un oyente de {@code StudentEnrolled} que falla, como el de otro módulo. */
	@Bean
	CuentasEconomiaIT.Saboteador saboteadorDeInscripciones() {
		return new CuentasEconomiaIT.Saboteador();
	}

	/** Registra los eventos de {@code economy} que llegan después del commit. */
	@Bean
	EconomiaSpiIT.Oyente oyenteDeEconomia() {
		return new EconomiaSpiIT.Oyente();
	}
}
