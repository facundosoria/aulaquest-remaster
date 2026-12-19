package com.aulaquest.challenges.infrastructure;

import java.util.Optional;

import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.courses.spi.StaffRole;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec, con los permisos reales que {@link ChallengesPermissionGrants} da a
 * cada rol y el papel en la cohorte que da {@code courses}.
 */
class ChallengesAccessTest {

	private static final ChallengesPermissionGrants GRANTS = new ChallengesPermissionGrants();

	@Test
	void ven_todos_los_desafios_cualquier_papel_tambien_solo_lectura_y_el_administrador() {
		for (StaffRole papel : StaffRole.values()) {
			assertThat(acceso("PROFESSOR", papel, false).canSeeAll()).as(papel.name()).isTrue();
			assertThat(acceso("GESTOR", papel, false).canSeeAll()).as(papel.name()).isTrue();
		}
		assertThat(acceso("ADMIN", null, false).canSeeAll()).isTrue();
		assertThat(acceso("PROFESSOR", null, false).canSeeAll()).isFalse();
		assertThat(acceso("GESTOR", null, false).canSeeAll()).isFalse();
		assertThat(acceso("STUDENT", null, true).canSeeAll()).isFalse();
	}

	@Test
	void escribe_el_papel_de_gestor_o_docente_y_el_administrador_sin_papel() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR, false).canWrite()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.GESTOR, false).canWrite()).isTrue();
		assertThat(acceso("GESTOR", StaffRole.GESTOR, false).canWrite()).isTrue();
		assertThat(acceso("ADMIN", null, false).canWrite()).isTrue();

		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY, false).canWrite()).isFalse();
		assertThat(acceso("PROFESSOR", null, false).canWrite()).isFalse();
		assertThat(acceso("GESTOR", null, false).canWrite()).isFalse();
		assertThat(acceso("STUDENT", null, true).canWrite()).isFalse();
	}

	@Test
	void los_resultados_cualquier_papel_o_el_administrador() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY, false).canSeeResults()).isTrue();
		assertThat(acceso("GESTOR", StaffRole.GESTOR, false).canSeeResults()).isTrue();
		assertThat(acceso("ADMIN", null, false).canSeeResults()).isTrue();
		assertThat(acceso("PROFESSOR", null, false).canSeeResults()).isFalse();
		assertThat(acceso("STUDENT", null, true).canSeeResults()).isFalse();
	}

	@Test
	void abre_y_entrega_solo_el_alumno_que_cursa_y_lo_suyo_lo_sigue_viendo() {
		assertThat(acceso("STUDENT", null, true).canAttempt()).isTrue();
		assertThat(acceso("STUDENT", null, false).canAttempt()).isFalse();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR, true).canAttempt()).isFalse();
		assertThat(acceso("ADMIN", null, true).canAttempt()).isFalse();
		assertThat(ChallengesAccess.canSeeOwn(GRANTS.forRole("STUDENT"))).isTrue();
		assertThat(ChallengesAccess.canSeeOwn(GRANTS.forRole("PROFESSOR"))).isFalse();
	}

	private static ChallengesAccess acceso(String rol, StaffRole papel, boolean cursa) {
		return new ChallengesAccess(Optional.ofNullable(papel), cursa, GRANTS.forRole(rol));
	}
}
