package com.aulaquest.courses;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.spi.CohortArchiveCondition;
import com.aulaquest.courses.spi.event.CohortArchived;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.BASE;
import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** Condición final y archivo. Criterios 16 a 18. */
@IntegrationTest
public class ArchivoIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final CohortesIT.Oyente oyente;
	private final Bloqueo bloqueo;

	@Autowired
	ArchivoIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, CohortesIT.Oyente oyente, Bloqueo bloqueo) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.oyente = oyente;
		this.bloqueo = bloqueo;
	}

	/** Criterio 16. */
	@Test
	void no_se_archiva_con_pendientes_ni_sin_condicion_final() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID enrollment = enroll(escuela.as(Role.STUDENT), cohort, "1");

		blocked(archive(docente, cohort.id()), "PENDING_ENROLLMENTS", 1);
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		blocked(archive(docente, cohort.id()), "MISSING_FINAL_STATUS", 1);

		get(docente, "/cohorts/{id}", cohort.id()).expectStatus().isOk().expectBody()
				.jsonPath("$.status").isEqualTo("ACTIVE").jsonPath("$.invitationCode").isEqualTo(cohort.code());
		assertThat(oyente.about(cohort.id())).noneMatch(CohortArchived.class::isInstance);
	}

	/** La condición final: por lote, solo de validadas y activas de esa cohorte, todo o nada. */
	@Test
	void la_condicion_final_se_carga_por_lote_y_todo_o_nada() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID ana = validated(docente, enroll(escuela.as(Role.STUDENT), cohort, "1"));
		UUID beto = validated(docente, enroll(cursos.cuenta(escuela, Role.STUDENT, "Beto").client(), cohort, "2"));
		UUID pendiente = enroll(cursos.cuenta(escuela, Role.STUDENT, "Pendiente").client(), cohort, "3");
		UUID retirada = validated(docente, enroll(cursos.cuenta(escuela, Role.STUDENT, "Retirada").client(), cohort, "4"));
		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "se fue"), retirada).expectStatus().isOk();
		Cursos.Activa otraCohorte = cursos.cohorteActiva(escuela, docente);
		UUID deOtra = validated(docente, enroll(cursos.cuenta(escuela, Role.STUDENT, "Otra").client(), otraCohorte, "5"));

		// Cada lote con un ítem que no corresponde es 409 y no cambia nada, tampoco los buenos.
		for (UUID ajena : List.of(pendiente, retirada, deOtra, UUID.randomUUID())) {
			finalStatuses(docente, cohort.id(), List.of(item(ana, "PROMOTED"), item(ajena, "REGULAR")))
					.expectStatus().isEqualTo(409).expectBody()
					.jsonPath("$.type").isEqualTo(PROBLEM + "conflict").jsonPath("$.enrollmentId").isEqualTo(ajena.toString());
		}
		// Mal armados: 400.
		List<Map<String, Object>> tope = new ArrayList<>();
		for (int i = 0; i <= 500; i++) {
			tope.add(item(UUID.randomUUID(), "REGULAR"));
		}
		for (List<Map<String, Object>> items : List.of(List.<Map<String, Object>>of(), tope,
				List.of(item(ana, "PROMOTED"), item(ana, "REGULAR")), List.of(item(ana, "LIBRE")),
				List.of(Map.<String, Object>of("enrollmentId", ana.toString())))) {
			finalStatuses(docente, cohort.id(), items).expectStatus().isBadRequest();
		}
		docente.put().uri(BASE + "/cohorts/{id}/final-statuses", cohort.id()).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of()).exchange().expectStatus().isBadRequest();
		assertThat(finalStatusOf(docente, cohort.id(), ana)).isNull();

		assertThat(items(finalStatuses(docente, cohort.id(),
				List.of(item(beto, "DROPPED_OUT"), item(ana, "PROMOTED"))).expectStatus().isOk()))
				.extracting(e -> e.get("id"), e -> e.get("finalStatus"))
				.containsExactly(tuple(beto.toString(), "DROPPED_OUT"), tuple(ana.toString(), "PROMOTED"));
		// Se puede corregir mientras la cohorte esté activa.
		finalStatuses(docente, cohort.id(), List.of(item(ana, "REGULAR"))).expectStatus().isOk();
		assertThat(finalStatusOf(docente, cohort.id(), ana)).isEqualTo("REGULAR");

		// Quién: el de solo lectura y el alumno no; el docente y el gestor sin papel tampoco.
		Cursos.Cuenta lector = cursos.cuenta(escuela, Role.PROFESSOR, "Lector");
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", lector.id(), "role", "PROFESSOR_READ_ONLY"),
				cohort.id()).expectStatus().isCreated();
		finalStatuses(lector.client(), cohort.id(), List.of(item(ana, "NOT_REGULAR"))).expectStatus().isForbidden();
		finalStatuses(escuela.as(Role.STUDENT), cohort.id(), List.of(item(ana, "PROMOTED"))).expectStatus().isForbidden();
		finalStatuses(cursos.cuenta(escuela, Role.PROFESSOR, "Ajeno").client(), cohort.id(),
				List.of(item(ana, "NOT_REGULAR"))).expectStatus().isForbidden();
		finalStatuses(escuela.as(Role.GESTOR), cohort.id(), List.of(item(ana, "NOT_REGULAR"))).expectStatus().isForbidden();
		assertThat(finalStatusOf(docente, cohort.id(), ana)).isEqualTo("REGULAR");
		// El administrador sí, sin papel, como en el sistema viejo (revisión de courses, H4).
		finalStatuses(escuela.as(Role.ADMIN), cohort.id(), List.of(item(ana, "NOT_REGULAR"))).expectStatus().isOk();
		assertThat(finalStatusOf(docente, cohort.id(), ana)).isEqualTo("NOT_REGULAR");

		// En un borrador no hay a quién.
		UUID borrador = cursos.cohorte(escuela, docente, Cursos.materia(docente, "Borrador"));
		finalStatuses(docente, borrador, List.of(item(ana, "REGULAR"))).expectStatus().isEqualTo(409);
	}

	/** Criterio 17, y el código liberado. */
	@Test
	void con_todo_resuelto_se_archiva_libera_el_codigo_y_se_anuncia() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID enrollment = validated(docente, enroll(alumno, cohort, "1"));
		UUID rechazada = enroll(cursos.cuenta(escuela, Role.STUDENT, "Rechazada").client(), cohort, "2");
		post(docente, "/enrollments/{id}/reject", Map.of("reason", "no"), rechazada).expectStatus().isOk();
		finalStatuses(docente, cohort.id(), List.of(item(enrollment, "PROMOTED"))).expectStatus().isOk();

		archive(docente, cohort.id()).expectStatus().isOk().expectBody()
				.jsonPath("$.status").isEqualTo("ARCHIVED").jsonPath("$.invitationCode").doesNotExist()
				.jsonPath("$.myRole").isEqualTo("PROFESSOR");

		assertThat(oyente.about(cohort.id())).filteredOn(CohortArchived.class::isInstance).singleElement()
				.isInstanceOfSatisfying(CohortArchived.class,
						event -> assertThat(event.organizationId()).isEqualTo(escuela.id()));
		archive(docente, cohort.id()).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "conflict");
		// Archivada no cambia.
		finalStatuses(docente, cohort.id(), List.of(item(enrollment, "REGULAR"))).expectStatus().isEqualTo(409);
		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "tarde"), enrollment).expectStatus().isEqualTo(409);
		post(docente, "/cohorts/{id}/activate", Map.of(), cohort.id()).expectStatus().isEqualTo(409);
		// El alumno la sigue viendo, con su condición.
		get(alumno, "/cohorts/{id}", cohort.id()).expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("ARCHIVED");
		assertThat(get(alumno, "/enrollments/me").expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody())
				.extracting(e -> e.get("finalStatus")).containsExactly("PROMOTED");

		// El código viejo ya no inscribe: dice que cerró. Otra cohorte lo toma y desde ahí inscribe a ella.
		RestTestClient nuevo = cursos.cuenta(escuela, Role.STUDENT, "Nuevo").client();
		post(nuevo, "/enrollments", Map.of("invitationCode", cohort.code(), "studentNumber", "9"))
				.expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "cohort-not-open").jsonPath("$.reason").isEqualTo("NOT_ACTIVE");
		Cursos.Activa siguiente = cursos.cohorteActiva(escuela, docente);
		docente.put().uri(BASE + "/cohorts/{id}/invitation-code", siguiente.id()).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("code", cohort.code())).exchange().expectStatus().isOk();
		post(nuevo, "/enrollments", Map.of("invitationCode", cohort.code(), "studentNumber", "9"))
				.expectStatus().isCreated().expectBody().jsonPath("$.cohortId").isEqualTo(siguiente.id().toString());
	}

	/** Quién archiva: papel con escritura, o el administrador en cualquiera. */
	@Test
	void archiva_quien_tiene_papel_o_el_administrador() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		Cursos.Cuenta lector = cursos.cuenta(escuela, Role.PROFESSOR, "Lector");
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", lector.id(), "role", "PROFESSOR_READ_ONLY"),
				cohort.id()).expectStatus().isCreated();

		archive(lector.client(), cohort.id()).expectStatus().isForbidden();
		archive(cursos.cuenta(escuela, Role.PROFESSOR, "Ajeno").client(), cohort.id()).expectStatus().isForbidden();
		archive(escuela.as(Role.GESTOR), cohort.id()).expectStatus().isForbidden();
		archive(escuela.as(Role.STUDENT), cohort.id()).expectStatus().isForbidden();
		archive(escuela.as(Role.ADMIN), cohort.id()).expectStatus().isOk().expectBody()
				.jsonPath("$.status").isEqualTo("ARCHIVED");

		UUID borrador = cursos.cohorte(escuela, docente, Cursos.materia(docente, "Borrador"));
		archive(docente, borrador).expectStatus().isEqualTo(409);
	}

	/** Criterio 18. */
	@Test
	void la_condicion_de_otro_modulo_frena_el_archivo_con_su_motivo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		bloqueo.block(cohort.id());

		archive(docente, cohort.id()).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "cohort-archive-blocked")
				.jsonPath("$.reason").isEqualTo(Bloqueo.REASON).jsonPath("$.count").doesNotExist();
		get(docente, "/cohorts/{id}", cohort.id()).expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("ACTIVE");
		assertThat(oyente.about(cohort.id())).noneMatch(CohortArchived.class::isInstance);

		bloqueo.release(cohort.id());
		archive(docente, cohort.id()).expectStatus().isOk();
	}

	private static RestTestClient.ResponseSpec archive(RestTestClient client, UUID cohort) {
		return post(client, "/cohorts/{id}/archive", Map.of(), cohort);
	}

	private static void blocked(RestTestClient.ResponseSpec response, String reason, int count) {
		response.expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "cohort-archive-blocked")
				.jsonPath("$.reason").isEqualTo(reason).jsonPath("$.count").isEqualTo(count);
	}

	private static UUID enroll(RestTestClient student, Cursos.Activa cohort, String studentNumber) {
		return id(post(student, "/enrollments", Map.of("invitationCode", cohort.code(), "studentNumber", studentNumber))
				.expectStatus().isCreated());
	}

	private static UUID validated(RestTestClient professor, UUID enrollment) {
		post(professor, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return enrollment;
	}

	private static Map<String, Object> item(UUID enrollment, String status) {
		return Map.of("enrollmentId", enrollment.toString(), "status", status);
	}

	private static RestTestClient.ResponseSpec finalStatuses(RestTestClient client, UUID cohort,
			List<Map<String, Object>> items) {
		return client.put().uri(BASE + "/cohorts/{id}/final-statuses", cohort).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("items", items)).exchange();
	}

	private static Object finalStatusOf(RestTestClient professor, UUID cohort, UUID enrollment) {
		return items(get(professor, "/cohorts/{id}/enrollments?size=100", cohort).expectStatus().isOk()).stream()
				.filter(e -> enrollment.toString().equals(e.get("id"))).findFirst().orElseThrow().get("finalStatus");
	}

	/**
	 * La condición de archivo de un módulo de prueba: frena solo las cohortes que se le marcan. Se
	 * registra en {@code PostgresTestConfiguration}, como el oyente.
	 */
	public static final class Bloqueo implements CohortArchiveCondition {

		static final String REASON = "OPEN_CHALLENGE_ATTEMPTS";

		private final Set<UUID> blocked = ConcurrentHashMap.newKeySet();

		void block(UUID cohortId) {
			blocked.add(cohortId);
		}

		void release(UUID cohortId) {
			blocked.remove(cohortId);
		}

		@Override
		public Optional<String> blockingReason(UUID cohortId) {
			return blocked.contains(cohortId) ? Optional.of(REASON) : Optional.empty();
		}
	}
}
