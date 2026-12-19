package com.aulaquest.identity;

import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** {@link OrganizationDirectory}: las organizaciones activas, para lo que recorre todas. */
@IntegrationTest
class DirectorioDeOrganizacionesIT {

	private final TestOrganizations organizations;
	private final OrganizationDirectory directory;
	private final JdbcTemplate jdbc;

	@Autowired
	DirectorioDeOrganizacionesIT(TestOrganizations organizations, OrganizationDirectory directory, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.directory = directory;
		this.jdbc = jdbc;
	}

	@Test
	void una_suspendida_no_aparece_y_no_hace_falta_organizacion_en_el_hilo() {
		TestOrganization activa = organizations.create();
		TestOrganization suspendida = organizations.create();
		// Todavía no hay endpoint para suspender una organización.
		jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", suspendida.id());

		assertThat(TenantScope.current()).isEmpty();
		assertThat(directory.activeIds()).contains(activa.id()).doesNotContain(suspendida.id());
		// Desde dentro de una organización da lo mismo: es global.
		assertThat(TenantScope.call(activa.id(), directory::activeIds)).contains(activa.id())
				.doesNotContain(suspendida.id());
	}
}
