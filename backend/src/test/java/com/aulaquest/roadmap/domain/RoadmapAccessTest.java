package com.aulaquest.roadmap.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec con los permisos reales de cada rol ({@link RoadmapPermissions#forRole}, que es
 * lo que declara {@code RoadmapPermissionGrants}) y cada papel posible en la cohorte.
 */
class RoadmapAccessTest {

	private static final Optional<StaffRole> SIN_PAPEL = Optional.empty();

	@Test
	void ver_el_camino_cualquier_papel_o_administrador_o_gestor_en_cualquiera() {
		assertThat(standing("PROFESSOR", StaffRole.PROFESSOR).canRead()).isTrue();
		assertThat(standing("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canRead()).isTrue();
		assertThat(standing("GESTOR", StaffRole.GESTOR).canRead()).isTrue();
		assertThat(standing("ADMIN", null).canRead()).isTrue();
		assertThat(standing("GESTOR", null).canRead()).isTrue();
		assertThat(standing("PROFESSOR", null).canRead()).isFalse();
		assertThat(standing("STUDENT", null).canRead()).isFalse();
		assertThat(new RoadmapStanding(RoadmapPermissions.forRole("STUDENT"), Optional.of(StaffRole.PROFESSOR), true).canRead())
				.isFalse();
	}

	@Test
	void armar_el_camino_papel_de_escritura_o_administrador_o_gestor_en_cualquiera() {
		assertThat(standing("PROFESSOR", StaffRole.PROFESSOR).canWrite()).isTrue();
		assertThat(standing("PROFESSOR", StaffRole.GESTOR).canWrite()).isTrue();
		assertThat(standing("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canWrite()).isFalse();
		assertThat(standing("PROFESSOR", null).canWrite()).isFalse();
		assertThat(standing("ADMIN", null).canWrite()).isTrue();
		assertThat(standing("GESTOR", null).canWrite()).isTrue();
		assertThat(standing("STUDENT", null).canWrite()).isFalse();
	}

	@Test
	void su_propio_camino_solo_el_alumno_validado() {
		assertThat(new RoadmapStanding(RoadmapPermissions.forRole("STUDENT"), SIN_PAPEL, true).canSeeOwnProgress()).isTrue();
		assertThat(new RoadmapStanding(RoadmapPermissions.forRole("STUDENT"), SIN_PAPEL, false).canSeeOwnProgress()).isFalse();
		assertThat(new RoadmapStanding(RoadmapPermissions.forRole("PROFESSOR"), SIN_PAPEL, true).canSeeOwnProgress()).isFalse();
	}

	@Test
	void el_camino_de_un_alumno_lo_ve_el_docente_con_cualquier_papel_y_el_administrador_pero_no_el_gestor() {
		assertThat(standing("PROFESSOR", StaffRole.PROFESSOR).canSeeStudentProgress()).isTrue();
		assertThat(standing("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canSeeStudentProgress()).isTrue();
		assertThat(standing("PROFESSOR", StaffRole.GESTOR).canSeeStudentProgress()).isTrue();
		assertThat(standing("ADMIN", null).canSeeStudentProgress()).isTrue();
		assertThat(standing("PROFESSOR", null).canSeeStudentProgress()).isFalse();
		assertThat(standing("GESTOR", StaffRole.GESTOR).canSeeStudentProgress()).isFalse();
		assertThat(standing("GESTOR", null).canSeeStudentProgress()).isFalse();
		assertThat(new RoadmapStanding(RoadmapPermissions.forRole("STUDENT"), SIN_PAPEL, true).canSeeStudentProgress()).isFalse();
	}

	@Test
	void son_seis_permisos_y_un_rol_desconocido_no_tiene_ninguno() {
		assertThat(RoadmapPermissions.forRole("ADMIN")).containsExactlyInAnyOrder(RoadmapPermissions.ROADMAPS_READ,
				RoadmapPermissions.ROADMAPS_WRITE, RoadmapPermissions.ROADMAPS_MANAGE_ALL, RoadmapPermissions.PROGRESS_READ_ALL);
		assertThat(RoadmapPermissions.forRole("GESTOR")).doesNotContain(RoadmapPermissions.PROGRESS_READ,
				RoadmapPermissions.PROGRESS_READ_ALL);
		assertThat(RoadmapPermissions.forRole("OTRO")).isEmpty();
	}

	private static RoadmapStanding standing(String role, StaffRole papel) {
		Set<String> permissions = RoadmapPermissions.forRole(role);
		return new RoadmapStanding(permissions, Optional.ofNullable(papel), false);
	}
}
