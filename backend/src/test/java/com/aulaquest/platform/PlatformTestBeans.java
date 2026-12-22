package com.aulaquest.platform;

import java.sql.SQLException;
import java.util.Optional;

import com.aulaquest.platform.spi.security.RequestAuthenticator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.transaction.CannotCreateTransactionException;

/** Los beans de prueba de {@code platform}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class PlatformTestBeans {

	/**
	 * Con este encabezado, el autenticador de sonda falla como si la base no respondiera; con el valor
	 * {@code sql}, como con una consulta mal escrita.
	 */
	public static final String BASE_CAIDA = "X-Sonda-Base-Caida";

	/** Sin el encabezado no reconoce a nadie, así que no cambia nada en los demás tests. */
	@Bean
	RequestAuthenticator autenticadorSinBase() {
		return request -> {
			String falla = request.getHeader(BASE_CAIDA);
			if ("sql".equals(falla)) {
				throw new InvalidDataAccessResourceUsageException("sonda",
						new SQLException("no existe la tabla (sonda)", "42P01"));
			}
			if (falla != null) {
				throw new CannotCreateTransactionException("La base no responde (sonda)");
			}
			return Optional.empty();
		};
	}
}
