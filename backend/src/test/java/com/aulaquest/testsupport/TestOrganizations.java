package com.aulaquest.testsupport;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.OrganizationService;
import com.aulaquest.identity.application.OrganizationView;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Crea organizaciones de prueba. Como no hay limpieza entre tests, cada test pide la suya:
 *
 * <pre>{@code
 * TestOrganization escuela = organizations.create();
 * escuela.as(Role.ADMIN).get().uri("/api/v1/accounts").exchange().expectStatus().isOk();
 * }</pre>
 */
public class TestOrganizations {

	private final OrganizationService organizations;
	private final AccountService accounts;
	private final ObjectProvider<RestTestClient> http;
	private final ObjectProvider<JdbcTemplate> jdbc;

	TestOrganizations(OrganizationService organizations, AccountService accounts, ObjectProvider<RestTestClient> http,
			ObjectProvider<JdbcTemplate> jdbc) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.http = http;
		this.jdbc = jdbc;
	}

	/**
	 * Una organización que pide el código por correo al entrar. En los tests el segundo factor está
	 * apagado para toda la instalación; esta lo fuerza para sí misma.
	 */
	public TestOrganization createWithSecondFactor() {
		TestOrganization organization = create();
		// Todavía no hay endpoint para esto: lo va a tener la administración de organizaciones.
		jdbc.getObject().update("update identity_organization set email_second_factor = true where id = ?",
				organization.id());
		return organization;
	}

	/** Una organización nueva con un usuario activo por rol. */
	public TestOrganization create() {
		String slug = "org-" + UUID.randomUUID().toString().substring(0, 13);
		OrganizationView organization = organizations.create(slug, "Organización " + slug);
		Map<Role, TestUser> users = new EnumMap<>(Role.class);
		TenantScope.run(organization.id(), () -> {
			for (Role role : Role.values()) {
				String email = TestUser.emailOf(role);
				UUID id = accounts.provision(email, "Usuario", role.name(), TestUser.PASSWORD, role, false).id();
				users.put(role, new TestUser(id, email, TestUser.PASSWORD));
			}
		});
		return new TestOrganization(organization.id(), slug, users, http.getObject());
	}
}
