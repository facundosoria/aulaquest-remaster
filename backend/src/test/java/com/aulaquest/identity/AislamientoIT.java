package com.aulaquest.identity;

import java.util.List;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Una organización no ve nada de otra. Nada en el código de cuentas filtra por organización: lo
 * hace Hibernate con la organización del hilo, y esto es lo que lo prueba de punta a punta.
 */
@IntegrationTest
class AislamientoIT {

	private final TestOrganizations organizations;
	private final Accounts accounts;

	@Autowired
	AislamientoIT(TestOrganizations organizations, Accounts accounts) {
		this.organizations = organizations;
		this.accounts = accounts;
	}

	@Test
	void el_mismo_email_en_dos_organizaciones_son_dos_cuentas_y_cada_una_entra_a_la_suya() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		assertThat(a.user(Role.ADMIN).email()).isEqualTo(b.user(Role.ADMIN).email());

		me(a).jsonPath("$.account.id").isEqualTo(a.user(Role.ADMIN).id().toString())
				.jsonPath("$.organization.slug").isEqualTo(a.slug());
		me(b).jsonPath("$.account.id").isEqualTo(b.user(Role.ADMIN).id().toString())
				.jsonPath("$.organization.slug").isEqualTo(b.slug());
	}

	@Test
	void un_administrador_ve_solo_las_cuentas_de_su_organizacion() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();

		List<String> listed = a.as(Role.ADMIN).get().uri("/api/v1/accounts?size=100")
				.exchange()
				.expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<Listing>() { })
				.returnResult().getResponseBody().items().stream().map(Listing.Item::id).toList();

		assertThat(listed).containsExactlyInAnyOrderElementsOf(idsOf(a)).doesNotContainAnyElementsOf(idsOf(b));
		a.as(Role.ADMIN).get().uri("/api/v1/accounts/{id}", b.user(Role.STUDENT).id())
				.exchange()
				.expectStatus().isNotFound()
				.expectBody().jsonPath("$.type").isEqualTo("urn:aulaquest:problem:not-found");
	}

	/** El caso que un filtro escrito a mano deja pasar: código que corre sin haber fijado la organización. */
	@Test
	void sin_organizacion_en_el_hilo_no_se_ve_ninguna_cuenta() {
		TestOrganization a = organizations.create();
		UUID id = a.user(Role.ADMIN).id();

		assertThat(accounts.findById(id)).isEmpty();
		assertThat(TenantScope.call(a.id(), () -> accounts.findById(id))).isPresent();
	}

	private static RestTestClient.BodyContentSpec me(TestOrganization organization) {
		return organization.as(Role.ADMIN).get().uri("/api/v1/auth/me")
				.exchange()
				.expectStatus().isOk()
				.expectBody();
	}

	private static List<String> idsOf(TestOrganization organization) {
		return List.of(Role.values()).stream().map(role -> organization.user(role).id().toString()).toList();
	}

	private record Listing(List<Item> items) {

		private record Item(String id) {
		}
	}
}
