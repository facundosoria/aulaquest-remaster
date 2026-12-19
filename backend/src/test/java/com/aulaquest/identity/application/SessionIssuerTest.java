package com.aulaquest.identity.application;

import java.util.List;
import java.util.Set;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.security.PermissionGrants;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cómo {@code identity} suma los permisos de los demás módulos. La regla del nombre está en {@code PermissionGrantsTest}. */
class SessionIssuerTest {

	@Test
	void a_los_permisos_de_identity_se_suman_los_de_cada_modulo() {
		PermissionGrants module = role -> role.equals("PROFESSOR") ? Set.of("identity.probes.read") : Set.of();

		SessionIssuer issuer = issuerWith(module);

		assertThat(issuer.permissionsOf(Role.PROFESSOR)).containsExactly("identity.probes.read");
		assertThat(issuer.permissionsOf(Role.ADMIN)).containsExactlyInAnyOrder("identity.accounts.read", "identity.accounts.create");
	}

	/** Es lo que pasa al arrancar: Spring crea este bean con todos los {@code PermissionGrants}. */
	@Test
	void un_modulo_con_un_permiso_mal_declarado_no_deja_crear_el_servicio() {
		PermissionGrants foreign = role -> Set.of("administration.parameters.read");

		assertThatThrownBy(() -> issuerWith(foreign))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("administration.parameters.read");
	}

	private static SessionIssuer issuerWith(PermissionGrants... grants) {
		return new SessionIssuer(null, null, null, null, null, List.of(grants));
	}
}
