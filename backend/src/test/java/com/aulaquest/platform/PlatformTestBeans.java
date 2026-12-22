package com.aulaquest.platform;

import java.util.Optional;

import com.aulaquest.platform.spi.security.RequestAuthenticator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.CannotCreateTransactionException;

/** Los beans de prueba de {@code platform}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class PlatformTestBeans {

	/** Con este encabezado, el autenticador de sonda falla como si la base no respondiera. */
	public static final String BASE_CAIDA = "X-Sonda-Base-Caida";

	/** Sin el encabezado no reconoce a nadie, así que no cambia nada en los demás tests. */
	@Bean
	RequestAuthenticator autenticadorSinBase() {
		return request -> {
			if (request.getHeader(BASE_CAIDA) != null) {
				throw new CannotCreateTransactionException("La base no responde (sonda)");
			}
			return Optional.empty();
		};
	}
}
