package com.aulaquest.identity.application;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.aulaquest.identity.domain.IdentityPermissions;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.security.ModulePermissions;
import com.aulaquest.platform.spi.security.PermissionGrants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cómo {@code identity} suma los permisos de los demás módulos. La regla del nombre está en {@code PermissionGrantsTest}. */
class SessionIssuerTest {

	@Test
	void a_los_permisos_de_identity_se_suman_los_de_cada_modulo() {
		PermissionGrants module = role -> role.equals("PROFESSOR") ? Set.of("identity.probes.read") : Set.of();

		SessionIssuer issuer = issuerWith(module);

		assertThat(issuer.permissionsOf(Role.PROFESSOR)).containsExactly("identity.probes.read");
		assertThat(issuer.permissionsOf(Role.ADMIN)).containsExactlyInAnyOrder("identity.accounts.read", "identity.accounts.create",
				"identity.accounts.invite");
	}

	/** Es lo que pasa al arrancar: Spring crea este bean con todos los {@code PermissionGrants}. */
	@Test
	void un_modulo_con_un_permiso_mal_declarado_no_deja_crear_el_servicio() {
		PermissionGrants foreign = role -> Set.of("administration.parameters.read");

		assertThatThrownBy(() -> issuerWith(foreign))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("administration.parameters.read");
	}

	/** Los de {@code identity} no se saltean la regla: ni mal formados ni con el prefijo de otro módulo. */
	@ParameterizedTest
	@ValueSource(strings = {"administration.parameters.write", "Mal Formado"})
	void un_permiso_mal_declarado_por_identity_no_deja_crear_el_servicio(String permission) {
		Function<Role, Set<String>> identity =
				role -> role == Role.GESTOR ? Set.of(IdentityPermissions.ACCOUNTS_READ, permission) : IdentityPermissions.of(role);

		assertThatThrownBy(() -> SessionIssuer.withIdentity(List.of(), identity))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(permission);
	}

	@Test
	void los_permisos_de_identity_cumplen_la_regla() {
		ModulePermissions permissions = SessionIssuer.withIdentity(List.of(), IdentityPermissions::of);

		for (Role role : Role.values()) {
			assertThat(permissions.forRole(role.name())).isEqualTo(IdentityPermissions.of(role));
		}
	}

	private static SessionIssuer issuerWith(PermissionGrants... grants) {
		return new SessionIssuer(null, null, null, null, null, List.of(grants));
	}
}
