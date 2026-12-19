package com.aulaquest.platform.spi.security;

import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * La regla de los permisos que declara cada módulo. Las sondas viven en este paquete, así que son
 * del módulo {@code platform}: solo pueden dar {@code platform.*}.
 */
class PermissionGrantsTest {

	private static final List<String> ROLES = List.of("ADMIN", "GESTOR", "PROFESSOR", "STUDENT");

	@Test
	void junta_lo_que_da_cada_modulo_a_cada_rol() {
		ModulePermissions permissions = ModulePermissions.of(List.of(
				grants(Map.of("ADMIN", Set.of("platform.probes.read", "platform.probes.write"),
						"PROFESSOR", Set.of("platform.probes.read"))),
				grants(Map.of("ADMIN", Set.of("platform.probe-items.read", "platform.probes.read")))), ROLES);

		assertThat(permissions.forRole("ADMIN"))
				.containsExactlyInAnyOrder("platform.probes.read", "platform.probes.write", "platform.probe-items.read");
		assertThat(permissions.forRole("PROFESSOR")).containsExactly("platform.probes.read");
		assertThat(permissions.forRole("STUDENT")).isEmpty();
		assertThat(permissions.forRole("NO_EXISTE")).isEmpty();
	}

	@Test
	void sin_modulos_nadie_recibe_nada() {
		assertThat(ModulePermissions.of(List.of(), ROLES).forRole("ADMIN")).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"platform",                  // una parte
			"platform.probes",           // dos partes
			"platform.probes.read.all",  // cuatro partes
			"platform..read",            // parte vacía
			"platform.probes.",          // termina en punto
			".platform.probes.read",     // empieza con punto
			"Platform.probes.read",      // mayúsculas en el módulo
			"platform.Probes.read",      // mayúsculas en la entidad
			"platform.probes.READ",      // mayúsculas en la acción
			"platform.probes.read ",     // espacio al final
			" platform.probes.read",     // espacio al principio
			"platform.pro bes.read",     // espacio adentro
			"platform.1probes.read",     // empieza con dígito
			"platform.probes-.read",     // guion al final de una parte
			"platform.-probes.read",     // guion al principio de una parte
			"platform.probes_x.read",    // guion bajo
			"platform.probes.leer!",     // signo
			"platform.próbes.read",      // tilde
			""})
	void un_permiso_mal_formado_no_deja_arrancar(String permission) {
		assertThatThrownBy(() -> ModulePermissions.of(List.of(grants(Map.of("ADMIN", Set.of(permission)))), ROLES))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("no sigue modulo.entidad.accion");
	}

	@Test
	void un_permiso_nulo_no_deja_arrancar() {
		Set<String> withNull = new HashSet<>();
		withNull.add(null);
		assertThatThrownBy(() -> ModulePermissions.of(List.of(grants(Map.of("ADMIN", withNull))), ROLES))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("no sigue modulo.entidad.accion");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"identity.accounts.read",   // de otro módulo
			"administration.parameters.read",
			"platformx.probes.read",    // empieza igual que el módulo pero es otro
			"plat.probes.read"})        // un pedazo del nombre del módulo
	void un_modulo_no_da_permisos_de_otro(String permission) {
		assertThatThrownBy(() -> ModulePermissions.of(List.of(grants(Map.of("GESTOR", Set.of(permission)))), ROLES))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("no es del módulo platform");
	}

	/** Un proxy del JDK vive en {@code jdk.proxy*}: no se sabe de qué módulo es. */
	@Test
	void quien_no_vive_en_un_modulo_no_da_permisos() {
		PermissionGrants outside = (PermissionGrants) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] {PermissionGrants.class}, (proxy, method, args) -> Set.of("platform.probes.read"));

		assertThatThrownBy(() -> ModulePermissions.of(List.of(outside), ROLES))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("no está en un módulo");
	}

	@Test
	void devolver_null_en_vez_de_vacio_no_deja_arrancar() {
		assertThatThrownBy(() -> ModulePermissions.of(List.of(role -> null), ROLES))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("devuelve null");
	}

	@Test
	void el_error_nombra_todos_los_permisos_mal_declarados() {
		assertThatThrownBy(() -> ModulePermissions.of(List.of(grants(Map.of(
				"ADMIN", Set.of("platform.probes.read", "identity.accounts.read"),
				"STUDENT", Set.of("platform.probes")))), ROLES))
				.hasMessageContaining("identity.accounts.read")
				.hasMessageContaining("\"platform.probes\"")
				.message().doesNotContain("\"platform.probes.read\"");
	}

	private static PermissionGrants grants(Map<String, Set<String>> byRole) {
		return role -> byRole.getOrDefault(role, Set.of());
	}
}
