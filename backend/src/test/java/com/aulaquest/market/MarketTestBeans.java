package com.aulaquest.market;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Los beans de prueba de {@code market}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class MarketTestBeans {

	/** Registra los eventos de {@code market} que llegan después del commit. */
	@Bean
	CompraIT.Oyente oyenteDelMercado() {
		return new CompraIT.Oyente();
	}
}
