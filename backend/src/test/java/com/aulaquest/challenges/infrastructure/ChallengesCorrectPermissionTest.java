package com.aulaquest.challenges.infrastructure;

import java.util.Optional;

import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.courses.spi.StaffRole;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Quién corrige una nota: el gestor y el docente con papel de escritura; el administrador, no. */
class ChallengesCorrectPermissionTest {

	private static final ChallengesPermissionGrants GRANTS = new ChallengesPermissionGrants();

	@Test
	void corrige_el_papel_de_escritura_y_no_el_administrador_ni_el_de_solo_lectura() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR)).isTrue();
		assertThat(acceso("GESTOR", StaffRole.GESTOR)).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY)).isFalse();
		assertThat(acceso("PROFESSOR", null)).isFalse();
		assertThat(acceso("ADMIN", StaffRole.PROFESSOR)).isFalse();
		assertThat(acceso("STUDENT", null)).isFalse();
	}

	private static boolean acceso(String rol, StaffRole papel) {
		return new ChallengesAccess(Optional.ofNullable(papel), false, GRANTS.forRole(rol)).canCorrect();
	}
}
