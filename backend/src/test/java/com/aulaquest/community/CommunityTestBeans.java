package com.aulaquest.community;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Los beans de prueba de {@code community}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class CommunityTestBeans {

	/** Registra los eventos de {@code community} que llegan después del commit. */
	@Bean
	PublicacionesIT.Oyente oyenteDeComunidad() {
		return new PublicacionesIT.Oyente();
	}
}
