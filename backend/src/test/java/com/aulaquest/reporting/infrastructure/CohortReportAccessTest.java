package com.aulaquest.reporting.infrastructure;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.reporting.domain.CohortReportAccess;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Quién ve los reportes de una cohorte, con los permisos reales de cada rol. Criterios 6 a 8. Está en
 * este paquete para usar {@link ReportingPermissionGrants} y no junto a {@link CohortReportAccess}.
 */
class CohortReportAccessTest {

	private static final ReportingPermissionGrants GRANTS = new ReportingPermissionGrants();

	private static boolean ve(String role, Optional<StaffRole> papel) {
		return CohortReportAccess.canSee(GRANTS.forRole(role), role, papel);
	}

	@Test
	void el_administrador_ve_cualquiera_sin_papel() {
		assertThat(ve("ADMIN", Optional.empty())).isTrue();
		assertThat(CohortReportAccess.seesAll(GRANTS.forRole("ADMIN"))).isTrue();
	}

	@Test
	void el_docente_ve_donde_tiene_cualquier_papel() {
		assertThat(ve("PROFESSOR", Optional.of(StaffRole.PROFESSOR))).isTrue();
		assertThat(ve("PROFESSOR", Optional.of(StaffRole.PROFESSOR_READ_ONLY))).isTrue();
		assertThat(ve("PROFESSOR", Optional.of(StaffRole.GESTOR))).isTrue();
		assertThat(ve("PROFESSOR", Optional.empty())).isFalse();
		assertThat(CohortReportAccess.seesAll(GRANTS.forRole("PROFESSOR"))).isFalse();
	}

	@Test
	void el_gestor_ve_solo_donde_esta_asignado_como_gestor() {
		assertThat(ve("GESTOR", Optional.of(StaffRole.GESTOR))).isTrue();
		assertThat(ve("GESTOR", Optional.of(StaffRole.PROFESSOR))).isFalse();
		assertThat(ve("GESTOR", Optional.of(StaffRole.PROFESSOR_READ_ONLY))).isFalse();
		assertThat(ve("GESTOR", Optional.empty())).isFalse();
	}

	@Test
	void los_permisos_de_cada_rol_son_los_del_catalogo_viejo() {
		assertThat(GRANTS.forRole("ADMIN")).containsExactlyInAnyOrder("reporting.reports.read",
				"reporting.reports.read-all", "reporting.alerts.read", "reporting.alerts.manage");
		assertThat(GRANTS.forRole("GESTOR")).containsExactly("reporting.reports.read");
		assertThat(GRANTS.forRole("PROFESSOR"))
				.containsExactlyInAnyOrder("reporting.reports.read", "reporting.alerts.read");
		assertThat(GRANTS.forRole("STUDENT")).isEmpty();
		assertThat(ve("STUDENT", Optional.empty())).isFalse();
	}

	@Test
	void sin_el_permiso_de_toda_la_organizacion_el_papel_manda() {
		assertThat(CohortReportAccess.canSee(Set.of("reporting.reports.read"), "ADMIN", Optional.empty())).isFalse();
	}
}
