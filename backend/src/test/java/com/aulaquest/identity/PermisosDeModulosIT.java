package com.aulaquest.identity;

import java.util.List;
import java.util.Set;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.security.PermissionGrants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Un permiso que da otro módulo llega al usuario del pedido. La sonda la registra
 * {@code PostgresTestConfiguration} (la única configuración de test), así que el contexto sigue
 * siendo uno solo.
 */
@IntegrationTest
public class PermisosDeModulosIT {

	static final String PERMISO_DE_LA_SONDA = "identity.sonda.probar";

	private final TestOrganizations organizations;

	@Autowired
	PermisosDeModulosIT(TestOrganizations organizations) {
		this.organizations = organizations;
	}

	@Test
	void el_docente_ve_en_su_sesion_el_permiso_que_le_da_un_modulo() {
		TestOrganization escuela = organizations.create();

		assertThat(permissionsOf(escuela, Role.PROFESSOR)).contains(PERMISO_DE_LA_SONDA);
		assertThat(permissionsOf(escuela, Role.STUDENT)).doesNotContain(PERMISO_DE_LA_SONDA);
		assertThat(permissionsOf(escuela, Role.ADMIN))
				.contains("identity.accounts.read", "identity.accounts.create")
				.doesNotContain(PERMISO_DE_LA_SONDA);
	}

	private static List<String> permissionsOf(TestOrganization organization, Role role) {
		return organization.as(role).get().uri("/api/v1/auth/me")
				.exchange()
				.expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<Me>() { })
				.returnResult().getResponseBody().permissions();
	}

	private record Me(List<String> permissions) {
	}

	/** Un módulo de mentira que le da un permiso al docente. Vive en {@code identity}: solo puede dar {@code identity.*}. */
	public static final class Sonda implements PermissionGrants {

		@Override
		public Set<String> forRole(String role) {
			return role.equals(Role.PROFESSOR.name()) ? Set.of(PERMISO_DE_LA_SONDA) : Set.of();
		}
	}
}
