package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.courses.spi.StaffMember;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.hibernate.SessionEventListener;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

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
	private final EntityManager entityManager;
	private final TransactionTemplate transaction;

	@Autowired
	CursosSpiIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, CohortDirectory directory, CohortRoster roster, CohortMemberships memberships,
			EntityManager entityManager, TransactionTemplate transaction) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.directory = directory;
		this.roster = roster;
		this.memberships = memberships;
		this.entityManager = entityManager;
		this.transaction = transaction;
	}

	/**
	 * Cuenta solo las consultas de esta llamada, en su propia sesión. Las estadísticas de Hibernate son de toda la
	 * aplicación y sumaban las de los barridos programados que cayeran en ese momento.
	 */
	private <T> T counting(AtomicInteger queries, TestOrganization organization, Supplier<T> call) {
		return TenantScope.call(organization.id(), () -> transaction.execute(status -> {
			entityManager.unwrap(Session.class).addEventListeners(new SessionEventListener() {
				@Override
				public void jdbcPrepareStatementStart() {
					queries.incrementAndGet();
				}
			});
			return call.get();
		}));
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

	/** {@code notifications/T1}: el personal de una cohorte, con su papel y en una sola consulta. */
	@Test
	void el_personal_da_su_papel_en_la_cohorte_en_una_sola_consulta() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID docenteId = escuela.user(Role.PROFESSOR).id();
		Cursos.Activa activa = cursos.cohorteActiva(escuela, docente);
		UUID borrador = cursos.cohorte(escuela, docente, materia(docente, "Borrador"));
		Cursos.Cuenta gestor = cursos.cuenta(escuela, Role.GESTOR, "Gestor");
		Cursos.Cuenta lector = cursos.cuenta(escuela, Role.PROFESSOR, "Lector");
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", gestor.id(), "role", "GESTOR"), activa.id())
				.expectStatus().isCreated();
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", lector.id(), "role", "PROFESSOR_READ_ONLY"),
				activa.id()).expectStatus().isCreated();
		// Un alumno inscripto no es personal, y un papel en otra cohorte no cuenta.
		Cursos.Cuenta alumno = cursos.cuenta(escuela, Role.STUDENT, "Alumno");
		UUID deAlumno = enroll(alumno, activa, "A-1");
		AtomicInteger queries = new AtomicInteger();

		List<StaffMember> staff = counting(queries, escuela, () -> memberships.staff(activa.id()));

		assertThat(staff).containsExactly(new StaffMember(docenteId, StaffRole.PROFESSOR),
				new StaffMember(gestor.id(), StaffRole.GESTOR),
				new StaffMember(lector.id(), StaffRole.PROFESSOR_READ_ONLY));
		assertThat(queries).as("una consulta, no una por cuenta").hasValue(1);
		assertThat(TenantScope.call(escuela.id(), () -> memberships.staff(borrador)))
				.containsExactly(new StaffMember(docenteId, StaffRole.PROFESSOR));
		assertThat(TenantScope.call(escuela.id(), () -> memberships.staff(UUID.randomUUID()))).isEmpty();

		// Archivada, sigue dando a su personal; dada de baja, no existe.
		archivar(docente, activa.id(), deAlumno);
		assertThat(TenantScope.call(escuela.id(), () -> memberships.staff(activa.id()))).hasSize(3);
		docente.delete().uri(Cursos.BASE + "/cohorts/{id}", borrador).exchange().expectStatus().is2xxSuccessful();
		assertThat(TenantScope.call(escuela.id(), () -> memberships.staff(borrador))).isEmpty();

		// Desde otra organización, la misma cohorte no tiene a nadie.
		TestOrganization otra = organizations.create();
		assertThat(TenantScope.call(otra.id(), () -> memberships.staff(activa.id()))).isEmpty();
	}

	/** {@code notifications/T1}: las cohortes que la cuenta cursa son solo las de inscripción validada y sin retirar. */
	@Test
	void las_cohortes_del_alumno_son_las_validadas_sin_retirar_en_una_sola_consulta() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa validada = cursos.cohorteActiva(escuela, docente);
		Cursos.Activa archivada = cursos.cohorteActiva(escuela, docente);
		Cursos.Activa pendiente = cursos.cohorteActiva(escuela, docente);
		Cursos.Activa rechazada = cursos.cohorteActiva(escuela, docente);
		Cursos.Activa retirada = cursos.cohorteActiva(escuela, docente);
		Cursos.Activa dadaDeBaja = cursos.cohorteActiva(escuela, docente);
		Cursos.Cuenta ana = cursos.cuenta(escuela, Role.STUDENT, "Alvarez");
		UUID enValidada = enroll(ana, validada, "A-1");
		UUID enArchivada = enroll(ana, archivada, "A-2");
		enroll(ana, pendiente, "A-3");
		UUID enRechazada = enroll(ana, rechazada, "A-4");
		UUID enRetirada = enroll(ana, retirada, "A-5");
		UUID enBaja = enroll(ana, dadaDeBaja, "A-6");
		for (UUID enrollment : new UUID[] { enValidada, enRetirada, enBaja }) {
			post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		}
		post(docente, "/enrollments/{id}/reject", Map.of("reason", "no"), enRechazada).expectStatus().isOk();
		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "se fue"), enRetirada).expectStatus().isOk();
		archivar(docente, archivada.id(), enArchivada);
		docente.delete().uri(Cursos.BASE + "/cohorts/{id}", dadaDeBaja.id()).exchange().expectStatus()
				.is2xxSuccessful();
		AtomicInteger queries = new AtomicInteger();

		Set<UUID> cursa = counting(queries, escuela, () -> memberships.cohortsWhereStudent(ana.id()));

		assertThat(cursa).containsExactlyInAnyOrder(validada.id(), archivada.id());
		assertThat(queries).as("una consulta, no una por cohorte").hasValue(1);
		assertThat(TenantScope.call(escuela.id(), () -> memberships.cohortsWhereStudent(UUID.randomUUID()))).isEmpty();
		TestOrganization otra = organizations.create();
		assertThat(TenantScope.call(otra.id(), () -> memberships.cohortsWhereStudent(ana.id()))).isEmpty();
	}

	@Test
	void sin_organizacion_en_el_hilo_el_personal_y_las_cohortes_del_alumno_no_se_consultan() {
		UUID cualquiera = UUID.randomUUID();

		assertThatThrownBy(() -> memberships.staff(cualquiera)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> memberships.cohortsWhereStudent(cualquiera)).isInstanceOf(IllegalStateException.class);
	}

	/** Aprueba las inscripciones dadas, les carga la condición final y archiva la cohorte. */
	private static void archivar(RestTestClient docente, UUID cohort, UUID... enrollments) {
		for (UUID enrollment : enrollments) {
			post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		}
		List<Map<String, Object>> items = java.util.Arrays.stream(enrollments)
				.<Map<String, Object>>map(enrollment -> Map.of("enrollmentId", enrollment.toString(), "status", "REGULAR"))
				.toList();
		docente.put().uri(Cursos.BASE + "/cohorts/{id}/final-statuses", cohort)
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(Map.of("items", items)).exchange()
				.expectStatus().isOk();
		post(docente, "/cohorts/{id}/archive", Map.of(), cohort).expectStatus().isOk();
	}

	private static UUID enroll(Cursos.Cuenta student, Cursos.Activa cohort, String studentNumber) {
		return id(post(student.client(), "/enrollments",
				Map.of("invitationCode", cohort.code(), "studentNumber", studentNumber)).expectStatus().isCreated());
	}
}
