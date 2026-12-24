package com.aulaquest.courses.infrastructure;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.spi.StaffRole;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec, con los permisos reales de cada rol: por eso vive junto a
 * {@link CoursesPermissionGrants} y no junto a {@link CohortAccess}.
 */
class CohortAccessTest {

	private final CoursesPermissionGrants grants = new CoursesPermissionGrants();

	/**
	 * Rol de la cuenta, papel en la cohorte ({@code -} sin papel, {@code STUDENT} la cursa) y lo que
	 * puede: ver, editar (y el código), manejar (activar, dar de baja, docentes), ver los docentes,
	 * archivar, ver inscripciones, resolverlas, ver el código.
	 *
	 * <p>Las filas del gestor y del administrador son las del sistema viejo
	 * ({@code CohortMembershipResolver.getMembership}: sin papel, el administrador tiene {@code canWrite}
	 * por {@code canWriteAnyCohort()}, y con papel de solo lectura por {@code course.cohort-content.write};
	 * el gestor sin papel no ve la cohorte, pero activa y da de baja por
	 * {@code course.cohort-lifecycle.write} y maneja docentes por {@code course.cohort-management.write}).
	 */
	@ParameterizedTest(name = "{0} con papel {1}")
	@CsvSource({
			// Docente de la organización: solo donde tiene papel, y el de solo lectura solo mira.
			"PROFESSOR, GESTOR,              true,  true,  true,  true,  true,  true,  true,  true",
			"PROFESSOR, PROFESSOR,           true,  true,  true,  true,  true,  true,  true,  true",
			"PROFESSOR, PROFESSOR_READ_ONLY, true,  false, false, true,  false, true,  false, true",
			"PROFESSOR, -,                   false, false, false, false, false, false, false, false",
			// Gestor: activa, da de baja y maneja docentes en cualquiera; editar, archivar y resolver
			// inscripciones le piden papel con escritura; sin papel no la ve.
			"GESTOR,    PROFESSOR,           true,  true,  true,  true,  true,  true,  true,  true",
			"GESTOR,    PROFESSOR_READ_ONLY, true,  false, true,  true,  false, true,  false, true",
			"GESTOR,    -,                   false, false, true,  true,  false, false, false, true",
			// Administrador: todo en cualquiera, con papel o sin él.
			"ADMIN,     -,                   true,  true,  true,  true,  true,  true,  true,  true",
			"ADMIN,     PROFESSOR,           true,  true,  true,  true,  true,  true,  true,  true",
			"ADMIN,     PROFESSOR_READ_ONLY, true,  true,  true,  true,  true,  true,  true,  true",
			// Alumno: ve la que cursa (y sus docentes) y nada más.
			"STUDENT,   STUDENT,             true,  false, false, true,  false, false, false, false",
			"STUDENT,   -,                   false, false, false, false, false, false, false, false",
			// Un alumno anotado por error como docente no gana permisos de docente.
			"STUDENT,   PROFESSOR,           true,  false, false, true,  false, false, false, true",
	})
	void quien_puede_que(String accountRole, String cohortRole, boolean view, boolean edit, boolean manage,
			boolean professors, boolean archive, boolean readEnrollments, boolean writeEnrollments, boolean code) {
		CohortAccess access = access(accountRole, cohortRole);

		assertThat(access.canView()).as("ver").isEqualTo(view);
		assertThat(access.canEdit()).as("editar").isEqualTo(edit);
		assertThat(access.canManage()).as("manejar").isEqualTo(manage);
		assertThat(access.canSeeProfessors()).as("ver los docentes").isEqualTo(professors);
		assertThat(access.canArchive()).as("archivar").isEqualTo(archive);
		assertThat(access.canReadEnrollments()).as("ver inscripciones").isEqualTo(readEnrollments);
		assertThat(access.canWriteEnrollments()).as("resolver inscripciones").isEqualTo(writeEnrollments);
		assertThat(access.seesInvitationCode()).as("ver el código").isEqualTo(code);
	}

	@Test
	void sin_permisos_no_puede_nada_aunque_tenga_papel() {
		for (String role : new String[] {"OTRO", ""}) {
			CohortAccess access = new CohortAccess(Optional.of(StaffRole.GESTOR), true, grants.forRole(role));
			assertThat(access.canView()).isFalse();
			assertThat(access.canEdit()).isFalse();
			assertThat(access.canManage()).isFalse();
			assertThat(access.canSeeProfessors()).isFalse();
			assertThat(access.canArchive()).isFalse();
			assertThat(access.canReadEnrollments()).isFalse();
			assertThat(access.canWriteEnrollments()).isFalse();
		}
	}

	@Test
	void my_role_dice_el_papel_o_si_la_cursa() {
		assertThat(access("PROFESSOR", "PROFESSOR_READ_ONLY").myRole()).isEqualTo("PROFESSOR_READ_ONLY");
		assertThat(access("STUDENT", "STUDENT").myRole()).isEqualTo("STUDENT");
		assertThat(access("ADMIN", "-").myRole()).isNull();
	}

	@Test
	void quien_crea_queda_como_gestor_si_maneja_todas_y_si_no_como_docente() {
		assertThat(CohortAccess.creatorRole(grants.forRole("ADMIN"))).isEqualTo(StaffRole.GESTOR);
		assertThat(CohortAccess.creatorRole(grants.forRole("GESTOR"))).isEqualTo(StaffRole.GESTOR);
		assertThat(CohortAccess.creatorRole(grants.forRole("PROFESSOR"))).isEqualTo(StaffRole.PROFESSOR);
	}

	@Test
	void cada_rol_tiene_los_permisos_de_la_spec() {
		assertThat(grants.forRole("STUDENT")).containsExactlyInAnyOrder("courses.cohorts.read", "courses.enrollments.self",
				"courses.contents.read");
		assertThat(grants.forRole("PROFESSOR")).containsExactlyInAnyOrder("courses.course-bases.read",
				"courses.course-bases.write", "courses.cohorts.read", "courses.cohorts.create", "courses.cohorts.write",
				"courses.enrollments.read", "courses.enrollments.write", "courses.contents.read", "courses.contents.write",
				"courses.roster.write");
		assertThat(grants.forRole("GESTOR")).containsAll(grants.forRole("PROFESSOR"))
				.contains("courses.cohorts.manage-all").hasSize(11);
		assertThat(grants.forRole("ADMIN")).containsAll(grants.forRole("GESTOR")).contains("courses.cohorts.read-all",
				"courses.cohorts.write-all", "courses.cohorts.archive-all", "courses.enrollments.self").hasSize(15);
	}

	private CohortAccess access(String accountRole, String cohortRole) {
		Set<String> permissions = grants.forRole(accountRole);
		boolean student = cohortRole.equals("STUDENT");
		Optional<StaffRole> role = cohortRole.equals("-") || student ? Optional.empty()
				: Optional.of(StaffRole.valueOf(cohortRole));
		return new CohortAccess(role, student, permissions);
	}
}
