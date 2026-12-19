package com.aulaquest.courses;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** Criterio 20: lo que otro módulo ve de {@code courses} por su {@code spi}, siempre en una organización. */
@IntegrationTest
class CursosSpiIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final CohortDirectory directory;
	private final CohortRoster roster;
	private final CohortMemberships memberships;

	@Autowired
	CursosSpiIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, CohortDirectory directory, CohortRoster roster, CohortMemberships memberships) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.directory = directory;
		this.roster = roster;
		this.memberships = memberships;
	}

	@Test
	void el_padron_tiene_solo_los_validados_y_activos_con_nombre_y_legajo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		Cursos.Cuenta ana = cursos.cuenta(escuela, Role.STUDENT, "Alvarez");
		Cursos.Cuenta beto = cursos.cuenta(escuela, Role.STUDENT, "Benitez");
		Cursos.Cuenta pendiente = cursos.cuenta(escuela, Role.STUDENT, "Pendiente");
		Cursos.Cuenta rechazado = cursos.cuenta(escuela, Role.STUDENT, "Rechazado");
		Cursos.Cuenta retirado = cursos.cuenta(escuela, Role.STUDENT, "Retirado");
		UUID deAna = enroll(ana, cohort, "A-1");
		UUID deBeto = enroll(beto, cohort, "B-2");
		enroll(pendiente, cohort, "P-3");
		UUID deRechazado = enroll(rechazado, cohort, "R-4");
		UUID deRetirado = enroll(retirado, cohort, "X-5");
		for (UUID enrollment : new UUID[] { deBeto, deAna, deRetirado }) {
			post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		}
		post(docente, "/enrollments/{id}/reject", Map.of("reason", "no"), deRechazado).expectStatus().isOk();
		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "se fue"), deRetirado).expectStatus().isOk();

		assertThat(TenantScope.call(escuela.id(), () -> roster.validatedStudents(cohort.id())))
				.extracting(RosterStudent::accountId, RosterStudent::firstNames, RosterStudent::lastNames,
						RosterStudent::studentNumber)
				.containsExactly(tuple(ana.id(), "Otra", "Alvarez", "A-1"),
						tuple(beto.id(), "Otra", "Benitez", "B-2"));
		assertThat(TenantScope.call(escuela.id(), () -> roster.validatedStudents(cohort.id())))
				.allSatisfy(student -> assertThat(student.enrolledAt()).isNotNull());

		assertThat(TenantScope.call(escuela.id(), () -> memberships.isValidatedStudent(cohort.id(), ana.id()))).isTrue();
		for (Cursos.Cuenta nada : new Cursos.Cuenta[] { pendiente, rechazado, retirado }) {
			assertThat(TenantScope.call(escuela.id(), () -> memberships.isValidatedStudent(cohort.id(), nada.id())))
					.isFalse();
		}

		// Desde otra organización, la misma cohorte no tiene a nadie.
		TestOrganization otra = organizations.create();
		assertThat(TenantScope.call(otra.id(), () -> roster.validatedStudents(cohort.id()))).isEmpty();
		assertThat(TenantScope.call(otra.id(), () -> memberships.isValidatedStudent(cohort.id(), ana.id()))).isFalse();
	}

	@Test
	void el_papel_es_el_asignado_en_esa_cohorte() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID docenteId = escuela.user(Role.PROFESSOR).id();
		Cursos.Activa activa = cursos.cohorteActiva(escuela, docente);
		UUID borrador = cursos.cohorte(escuela, docente, materia(docente, "Borrador"));
		Cursos.Cuenta lector = cursos.cuenta(escuela, Role.PROFESSOR, "Lector");
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", lector.id(), "role", "PROFESSOR_READ_ONLY"),
				activa.id()).expectStatus().isCreated();

		assertThat(TenantScope.call(escuela.id(), () -> memberships.staffRole(activa.id(), docenteId)))
				.contains(StaffRole.PROFESSOR);
		assertThat(TenantScope.call(escuela.id(), () -> memberships.staffRole(activa.id(), lector.id())))
				.contains(StaffRole.PROFESSOR_READ_ONLY);
		assertThat(TenantScope.call(escuela.id(), () -> memberships.staffRole(borrador, lector.id()))).isEmpty();
		assertThat(TenantScope.call(escuela.id(),
				() -> memberships.staffRole(activa.id(), escuela.user(Role.ADMIN).id()))).isEmpty();
		assertThat(TenantScope.call(escuela.id(), () -> memberships.cohortsWhereStaff(docenteId)))
				.containsExactlyInAnyOrder(activa.id(), borrador);
		assertThat(TenantScope.call(escuela.id(), () -> memberships.cohortsWhereStaff(lector.id())))
				.containsExactly(activa.id());

		// Dada de baja, ya no la da nadie.
		docente.delete().uri(Cursos.BASE + "/cohorts/{id}", borrador).exchange().expectStatus().is2xxSuccessful();
		assertThat(TenantScope.call(escuela.id(), () -> memberships.staffRole(borrador, docenteId))).isEmpty();
		assertThat(TenantScope.call(escuela.id(), () -> memberships.cohortsWhereStaff(docenteId)))
				.containsExactly(activa.id());
		// Archivada, la sigue dando: de cualquier estado, como el sistema viejo (getCohortsForProfessor sin estado).
		post(docente, "/cohorts/{id}/archive", Map.of(), activa.id()).expectStatus().isOk();
		assertThat(TenantScope.call(escuela.id(), () -> memberships.cohortsWhereStaff(docenteId)))
				.containsExactly(activa.id());

		TestOrganization otra = organizations.create();
		assertThat(TenantScope.call(otra.id(), () -> memberships.staffRole(activa.id(), docenteId))).isEmpty();
		assertThat(TenantScope.call(otra.id(), () -> memberships.cohortsWhereStaff(docenteId))).isEmpty();
	}

	@Test
	void el_directorio_da_la_cohorte_de_la_organizacion_y_las_activas() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID materia = materia(docente, "Química");
		Map<String, Object> pedido = cursos.nuevaCohorte(escuela, materia);
		pedido.put("displayName", "Química 2027");
		UUID conNombre = id(Cursos.crearCohorte(docente, pedido).expectStatus().isCreated());
		post(docente, "/cohorts/{id}/activate", Map.of(), conNombre).expectStatus().isOk();
		UUID borrador = cursos.cohorte(escuela, docente, materia);

		assertThat(TenantScope.call(escuela.id(), () -> directory.find(conNombre))).contains(new CohortSummary(
				conNombre, materia, "Química 2027", CohortStatus.ACTIVE, cursos.hoy(escuela).plusDays(1),
				cursos.hoy(escuela).plusDays(1).plusMonths(4)));
		assertThat(TenantScope.call(escuela.id(), () -> directory.find(borrador)))
				.hasValueSatisfying(summary -> {
					assertThat(summary.name()).isEqualTo("Química");
					assertThat(summary.status()).isEqualTo(CohortStatus.DRAFT);
				});
		assertThat(TenantScope.call(escuela.id(), () -> directory.active())).extracting(CohortSummary::id)
				.containsExactly(conNombre);
		assertThat(TenantScope.call(escuela.id(), () -> directory.find(UUID.randomUUID()))).isEmpty();

		TestOrganization otra = organizations.create();
		assertThat(TenantScope.call(otra.id(), () -> directory.find(conNombre))).isEmpty();
		assertThat(TenantScope.call(otra.id(), () -> directory.active())).isEmpty();
	}

	@Test
	void sin_organizacion_en_el_hilo_no_consulta() {
		UUID cualquiera = UUID.randomUUID();

		assertThatThrownBy(() -> directory.find(cualquiera)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(directory::active).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> roster.validatedStudents(cualquiera)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> memberships.staffRole(cualquiera, cualquiera)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> memberships.cohortsWhereStaff(cualquiera)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> memberships.isValidatedStudent(cualquiera, cualquiera))
				.isInstanceOf(IllegalStateException.class);
	}

	private static UUID enroll(Cursos.Cuenta student, Cursos.Activa cohort, String studentNumber) {
		return id(post(student.client(), "/enrollments",
				Map.of("invitationCode", cohort.code(), "studentNumber", studentNumber)).expectStatus().isCreated());
	}
}
