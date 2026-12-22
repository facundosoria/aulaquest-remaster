package com.aulaquest.practical.domain;

import java.util.Optional;

import com.aulaquest.courses.spi.StaffRole;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** La tabla "Quién puede qué" de la spec, con los permisos reales de cada rol. */
class PracticalAccessTest {

	@ParameterizedTest(name = "{0} con papel {1}")
	@CsvSource(nullValues = "-", value = {
			// rol,     papel,               git,   ver,   editar, entregas, lo propio
			"ADMIN,     -,                   true,  true,  true,   true,     false",
			"GESTOR,    GESTOR,              false, true,  true,   true,     false",
			"PROFESSOR, PROFESSOR,           false, true,  true,   true,     false",
			"PROFESSOR, PROFESSOR_READ_ONLY, false, true,  false,  true,     false",
			"GESTOR,    -,                   false, false, false,  false,    false",
			"PROFESSOR, -,                   false, false, false,  false,    false",
			"STUDENT,   -,                   false, false, false,  false,    true",
			// Un papel en la cohorte sin el permiso no alcanza.
			"STUDENT,   PROFESSOR,           false, false, false,  false,    true",
			"OTRO,      PROFESSOR,           false, false, false,  false,    false"
	})
	void quien_puede_que(String rol, StaffRole papel, boolean git, boolean ver, boolean editar, boolean entregas,
			boolean propio) {
		PracticalAccess acceso = new PracticalAccess(Optional.ofNullable(papel), PracticalAccess.permissionsOf(rol));

		assertThat(PracticalAccess.canManageGit(acceso.permissions())).isEqualTo(git);
		assertThat(acceso.canReadContent()).isEqualTo(ver);
		assertThat(acceso.canWriteContent()).isEqualTo(editar);
		assertThat(acceso.canReadSubmissions()).isEqualTo(entregas);
		assertThat(acceso.canUseOwnAttempts()).isEqualTo(propio);
	}
}
