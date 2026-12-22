package com.aulaquest.identity;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Los beans de prueba de {@code identity}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class IdentityTestBeans {

	/**
	 * Un módulo de sonda que da un permiso al docente, para probar que los permisos de los módulos
	 * llegan a la sesión ({@code PermisosDeModulosIT}). Va acá y no anidado en su test: anidado
	 * sería una segunda configuración de contexto.
	 */
	@Bean
	PermissionGrants permisosDeLaSonda() {
		return new PermisosDeModulosIT.Sonda();
	}
}
