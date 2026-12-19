package com.aulaquest.theoretical.infrastructure;

import java.util.Optional;

import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.theoretical.domain.TheoreticalAccess;
import com.aulaquest.theoretical.domain.TheoreticalPermissions;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec, con los permisos reales que {@link TheoreticalPermissionGrants} da a
 * cada rol y el papel en la cohorte que da {@code courses}.
 */
class TheoreticalAccessTest {

	private static final TheoreticalPermissionGrants GRANTS = new TheoreticalPermissionGrants();

	@Test
	void el_banco_lo_ve_cualquier_papel_y_lo_carga_el_de_escritura_el_administrador_no() {
		for (StaffRole papel : StaffRole.values()) {
			assertThat(acceso("PROFESSOR", papel).canReadBank()).as(papel.name()).isTrue();
		}
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR).canWriteBank()).isTrue();
		assertThat(acceso("GESTOR", StaffRole.GESTOR).canWriteBank()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canWriteBank()).isFalse();
		for (String rol : new String[] {"ADMIN", "PROFESSOR", "GESTOR", "STUDENT"}) {
			assertThat(acceso(rol, null).canReadBank()).as(rol).isFalse();
			assertThat(acceso(rol, null).canWriteBank()).as(rol).isFalse();
		}
		assertThat(acceso("ADMIN", StaffRole.PROFESSOR).canReadBank()).isFalse();
	}

	@Test
	void la_composicion_la_ve_cualquier_papel_o_el_administrador_y_compone_el_de_escritura() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canReadComposition()).isTrue();
		assertThat(acceso("ADMIN", null).canReadComposition()).isTrue();
		assertThat(acceso("PROFESSOR", null).canReadComposition()).isFalse();
		assertThat(acceso("STUDENT", null).canReadComposition()).isFalse();

		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR).canCompose()).isTrue();
		assertThat(acceso("GESTOR", StaffRole.GESTOR).canCompose()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canCompose()).isFalse();
		assertThat(acceso("ADMIN", null).canCompose()).isFalse();
	}

	@Test
	void las_respuestas_de_un_intento_cualquier_papel_o_el_administrador_y_su_intento_el_alumno() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canReadAttempts()).isTrue();
		assertThat(acceso("ADMIN", null).canReadAttempts()).isTrue();
		assertThat(acceso("PROFESSOR", null).canReadAttempts()).isFalse();
		assertThat(acceso("STUDENT", null).canReadAttempts()).isFalse();
		assertThat(GRANTS.forRole("STUDENT")).containsExactly(TheoreticalPermissions.ATTEMPTS_SELF);
		assertThat(GRANTS.forRole("ADMIN")).doesNotContain(TheoreticalPermissions.ATTEMPTS_SELF);
	}

	private static TheoreticalAccess acceso(String rol, StaffRole papel) {
		return new TheoreticalAccess(Optional.ofNullable(papel), GRANTS.forRole(rol));
	}
}
