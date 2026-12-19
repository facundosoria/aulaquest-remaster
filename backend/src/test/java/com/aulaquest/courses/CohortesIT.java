package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.courses.spi.event.CohortActivated;
import com.aulaquest.courses.spi.event.CohortArchived;
import com.aulaquest.courses.spi.event.ProfessorAssigned;
import com.aulaquest.courses.spi.event.ProfessorUnassigned;
import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.courses.spi.event.StudentUnenrolled;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import static com.aulaquest.courses.Cursos.BASE;
import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.crearCohorte;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Cohortes: crear, activar, código, docentes y quién ve qué. Criterios 4 a 9. */
@IntegrationTest
public class CohortesIT {

	private static final String ALFABETO = "[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{10}";

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final Oyente oyente;

	@Autowired
	CohortesIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, Oyente oyente) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.oyente = oyente;
	}

	/** Criterio 4. */
	@Test
	void la_cohorte_nace_en_borrador_y_quien_la_crea_queda_asignado() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID ingles = materia(docente, "Inglés I");

		Map<String, Object> created = body(crearCohorte(docente, cursos.nuevaCohorte(escuela, ingles))
				.expectStatus().isCreated());

		UUID cohort = UUID.fromString((String) created.get("id"));
		assertThat(created).containsEntry("status", "DRAFT").containsEntry("myRole", "PROFESSOR")
				.containsEntry("startDate", cursos.hoy(escuela).plusDays(1).toString())
				.containsEntry("endDate", cursos.hoy(escuela).plusDays(1).plusMonths(4).toString())
				.containsEntry("courseBase", Map.of("id", ingles.toString(), "name", "Inglés I"));
		assertThat(created.get("invitationCode")).isNull();
		get(docente, "/cohorts/{id}/professors", cohort).expectStatus().isOk().expectBody()
				.jsonPath("$.length()").isEqualTo(1)
				.jsonPath("$[0].accountId").isEqualTo(escuela.user(Role.PROFESSOR).id().toString())
				.jsonPath("$[0].role").isEqualTo("PROFESSOR")
				.jsonPath("$[0].lastNames").isEqualTo("PROFESSOR");
		assertThat(oyente.about(cohort)).singleElement().isInstanceOfSatisfying(ProfessorAssigned.class, event -> {
			assertThat(event.organizationId()).isEqualTo(escuela.id());
			assertThat(event.accountId()).isEqualTo(escuela.user(Role.PROFESSOR).id());
			assertThat(event.role()).isEqualTo(StaffRole.PROFESSOR);
			assertThat(event.occurredAt()).isNotNull();
		});

		RestTestClient gestor = escuela.as(Role.GESTOR);
		assertThat(body(crearCohorte(gestor, cursos.nuevaCohorte(escuela, ingles)).expectStatus().isCreated()))
				.containsEntry("myRole", "GESTOR");
		RestTestClient admin = escuela.as(Role.ADMIN);
		assertThat(body(crearCohorte(admin, cursos.nuevaCohorte(escuela, ingles)).expectStatus().isCreated()))
				.containsEntry("myRole", "GESTOR");
	}

	/** Criterio 4: con otros docentes en la lista, y quien crea con el papel que diga la lista. */
	@Test
	void la_lista_de_docentes_suma_a_quien_crea() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID ayudante = cursos.cuenta(escuela, Role.PROFESSOR, "Ayudante").id();
		Map<String, Object> pedido = cursos.nuevaCohorte(escuela, materia(docente, "Física"));
		pedido.put("professors", List.of(Map.of("accountId", ayudante, "role", "PROFESSOR_READ_ONLY")));

		UUID cohort = id(crearCohorte(docente, pedido).expectStatus().isCreated());

		get(docente, "/cohorts/{id}/professors", cohort).expectStatus().isOk().expectBody()
				.jsonPath("$[*].role").value(roles -> assertThat(((List<?>) roles).stream().map(String::valueOf).toList())
						.containsExactlyInAnyOrder("PROFESSOR_READ_ONLY", "PROFESSOR"));
		assertThat(oyente.about(cohort)).hasSize(2).allMatch(ProfessorAssigned.class::isInstance);

		pedido.put("professors", List.of(Map.of("accountId", escuela.user(Role.PROFESSOR).id(), "role", "GESTOR")));
		assertThat(body(crearCohorte(docente, pedido).expectStatus().isCreated())).containsEntry("myRole", "GESTOR");
	}

	/** Criterio 5. */
	@Test
	void fechas_o_docentes_invalidos_responden_400_y_no_crean_nada() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID quimica = materia(docente, "Química");
		String hoy = cursos.hoy(escuela).toString();
		String ayer = cursos.hoy(escuela).minusDays(1).toString();
		String manana = cursos.hoy(escuela).plusDays(1).toString();
		String fin = cursos.hoy(escuela).plusMonths(4).toString();

		invalid(docente, escuela, quimica, Map.of("startDate", ayer));
		invalid(docente, escuela, quimica, Map.of("startDate", fin, "endDate", manana));
		invalid(docente, escuela, quimica, Map.of("startDate", manana, "endDate", manana));
		invalid(docente, escuela, quimica, Map.of("endDate", fin, "enrollmentDeadline",
				cursos.hoy(escuela).plusMonths(4).plusDays(1).toString()));
		invalid(docente, escuela, quimica, Map.of("enrollmentStartDate", fin, "enrollmentDeadline", manana));
		invalid(docente, escuela, quimica, Map.of("maxStudents", 0));
		invalid(docente, escuela, quimica, Map.of("professors",
				List.of(Map.of("accountId", otra.user(Role.PROFESSOR).id(), "role", "PROFESSOR"))));
		UUID ayudante = cursos.cuenta(escuela, Role.PROFESSOR, "Repetido").id();
		invalid(docente, escuela, quimica, Map.of("professors", List.of(
				Map.of("accountId", ayudante, "role", "PROFESSOR"), Map.of("accountId", ayudante, "role", "GESTOR"))));
		invalid(docente, escuela, quimica, Map.of("professors",
				List.of(Map.of("accountId", escuela.user(Role.STUDENT).id(), "role", "PROFESSOR"))));
		invalid(docente, escuela, quimica, Map.of("professors", List.of(Map.of("accountId", ayudante, "role", "JEFE"))));

		// Empezar hoy sí se puede.
		Map<String, Object> deHoy = cursos.nuevaCohorte(escuela, quimica);
		deHoy.put("startDate", hoy);
		crearCohorte(docente, deHoy).expectStatus().isCreated();
		assertThat(items(get(docente, "/cohorts?courseBaseId={id}", quimica).expectStatus().isOk())).hasSize(1);
	}

	/** Criterios 6 y 7. */
	@Test
	void el_docente_asignado_la_activa_y_recibe_el_codigo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID cohort = cursos.cohorte(escuela, docente, materia(docente, "Historia"));
		RestTestClient sinPapel = cursos.cuenta(escuela, Role.PROFESSOR, "Ajeno").client();

		post(sinPapel, "/cohorts/{id}/activate", Map.of(), cohort).expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
		patch(sinPapel, cohort, Map.of("displayName", "Historia de otro")).expectStatus().isForbidden();
		get(sinPapel, "/cohorts/{id}", cohort).expectStatus().isForbidden();

		Map<String, Object> active = body(post(docente, "/cohorts/{id}/activate", Map.of(), cohort).expectStatus().isOk());
		assertThat(active).containsEntry("status", "ACTIVE");
		assertThat((String) active.get("invitationCode")).matches(ALFABETO);
		assertThat(oyente.about(cohort)).filteredOn(CohortActivated.class::isInstance).hasSize(1)
				.allMatch(event -> ((CohortActivated) event).organizationId().equals(escuela.id()));

		post(docente, "/cohorts/{id}/activate", Map.of(), cohort).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "conflict");
		assertThat(oyente.about(cohort)).filteredOn(CohortActivated.class::isInstance).hasSize(1);
	}

	/**
	 * Criterio 7. Como el sistema viejo: el gestor de la organización activa, da de baja y maneja los
	 * docentes de una cohorte en la que no tiene papel, pero no la ve, no la edita ni le cambia el código
	 * ({@code canWrite} de {@code CohortMembershipResolver}); el administrador, todo.
	 */
	@Test
	void el_gestor_de_la_organizacion_activa_cualquiera_pero_sin_papel_no_la_edita() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID cohort = cursos.cohorte(escuela, docente, materia(docente, "Geografía"));
		RestTestClient gestor = escuela.as(Role.GESTOR);
		RestTestClient admin = escuela.as(Role.ADMIN);

		// Un PATCH vacío respondía 200 con toda la cohorte, código incluido, a quien no la puede ver.
		patch(gestor, cohort, Map.of()).expectStatus().isForbidden();
		patch(gestor, cohort, Map.of("displayName", "Geografía 2027")).expectStatus().isForbidden();
		code(gestor, cohort, "GEO-2027").expectStatus().isForbidden();
		post(gestor, "/cohorts/{id}/invitation-code", Map.of(), cohort).expectStatus().isForbidden();
		get(gestor, "/cohorts/{id}", cohort).expectStatus().isForbidden();
		// Los docentes sí: los maneja en cualquiera.
		get(gestor, "/cohorts/{id}/professors", cohort).expectStatus().isOk().expectBody().jsonPath("$.length()").isEqualTo(1);
		post(gestor, "/cohorts/{id}/activate", Map.of(), cohort).expectStatus().isOk()
				.expectBody().jsonPath("$.invitationCode").value(code -> assertThat((String) code).matches(ALFABETO));

		patch(admin, cohort, Map.of("displayName", "Geografía 2027", "maxStudents", 40)).expectStatus().isOk()
				.expectBody().jsonPath("$.displayName").isEqualTo("Geografía 2027")
				.jsonPath("$.maxStudents").isEqualTo(40)
				.jsonPath("$.myRole").doesNotExist();
		code(admin, cohort, "GEO-2027").expectStatus().isOk();
		get(docente, "/cohorts/{id}", cohort).expectStatus().isOk().expectBody()
				.jsonPath("$.displayName").isEqualTo("Geografía 2027").jsonPath("$.status").isEqualTo("ACTIVE")
				.jsonPath("$.invitationCode").isEqualTo("GEO-2027");
	}

	/** Criterio 8. */
	@Test
	void un_codigo_propio_se_guarda_en_mayusculas_y_no_se_repite() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID una = cursos.cohorteActiva(escuela, docente).id();
		UUID otra = cursos.cohorte(escuela, docente, materia(docente, "Otra"));

		code(docente, una, "ingles-2027").expectStatus().isOk().expectBody()
				.jsonPath("$.invitationCode").isEqualTo("INGLES-2027");
		code(docente, otra, " INGLES-2027 ").expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "conflict");
		for (String invalid : List.of("ñandú", "", "ingles 2027", "x".repeat(21))) {
			code(docente, otra, invalid).expectStatus().isBadRequest()
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
		}
		// En otra organización el mismo código está libre.
		TestOrganization vecina = organizations.create();
		UUID deLaVecina = cursos.cohorteActiva(vecina, vecina.as(Role.PROFESSOR)).id();
		code(vecina.as(Role.PROFESSOR), deLaVecina, "INGLES-2027").expectStatus().isOk();

		String generated = (String) body(post(docente, "/cohorts/{id}/invitation-code", Map.of(), una)
				.expectStatus().isOk()).get("invitationCode");
		assertThat(generated).matches(ALFABETO);
		// El que dejó libre lo toma otra.
		code(docente, otra, "ingles-2027").expectStatus().isOk();
	}

	/** Criterio 9. */
	@Test
	void cada_uno_lista_las_suyas_y_el_administrador_todas() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID suya = cursos.cohorte(escuela, docente, materia(docente, "Matemática"));
		Cursos.Cuenta otro = cursos.cuenta(escuela, Role.PROFESSOR, "Otro");
		UUID ajena = cursos.cohorte(escuela, otro.client(), materia(otro.client(), "Lengua"));

		assertThat(items(get(docente, "/cohorts").expectStatus().isOk())).extracting(c -> c.get("id"))
				.containsExactly(suya.toString());
		assertThat(items(get(otro.client(), "/cohorts").expectStatus().isOk())).extracting(c -> c.get("id"))
				.containsExactly(ajena.toString());
		List<Map<String, Object>> all = items(get(escuela.as(Role.ADMIN), "/cohorts").expectStatus().isOk());
		assertThat(all).extracting(c -> c.get("id")).containsExactlyInAnyOrder(suya.toString(), ajena.toString());
		assertThat(all).allSatisfy(c -> assertThat(c.get("myRole")).isNull());
		get(escuela.as(Role.ADMIN), "/cohorts/{id}", ajena).expectStatus().isOk();
		assertThat(items(get(escuela.as(Role.GESTOR), "/cohorts").expectStatus().isOk())).isEmpty();
		assertThat(items(get(escuela.as(Role.STUDENT), "/cohorts").expectStatus().isOk())).isEmpty();
		assertThat(items(get(escuela.as(Role.ADMIN), "/cohorts?status=ACTIVE").expectStatus().isOk())).isEmpty();
		get(docente, "/cohorts?status=CERRADA").expectStatus().isBadRequest();
	}

	@Test
	void los_docentes_se_suman_cambian_de_papel_y_se_quitan_pero_nunca_el_ultimo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID cohort = cursos.cohorte(escuela, docente, materia(docente, "Biología"));
		Cursos.Cuenta ayudante = cursos.cuenta(escuela, Role.PROFESSOR, "Ayudante");
		UUID yo = escuela.user(Role.PROFESSOR).id();

		post(docente, "/cohorts/{id}/professors", Map.of("accountId", ayudante.id(), "role", "PROFESSOR_READ_ONLY"), cohort)
				.expectStatus().isCreated().expectBody().jsonPath("$.role").isEqualTo("PROFESSOR_READ_ONLY")
				.jsonPath("$.lastNames").isEqualTo("Ayudante");
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", ayudante.id(), "role", "PROFESSOR"), cohort)
				.expectStatus().isEqualTo(409);
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", escuela.user(Role.STUDENT).id(), "role", "PROFESSOR"),
				cohort).expectStatus().isBadRequest();
		// El de solo lectura ve la cohorte pero no la cambia.
		get(ayudante.client(), "/cohorts/{id}", cohort).expectStatus().isOk().expectBody()
				.jsonPath("$.myRole").isEqualTo("PROFESSOR_READ_ONLY");
		patch(ayudante.client(), cohort, Map.of("displayName", "No")).expectStatus().isForbidden();

		ayudante.client().patch().uri(BASE + "/cohorts/{id}/professors/{account}", cohort, ayudante.id())
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("role", "PROFESSOR"))
				.exchange().expectStatus().isForbidden();
		docente.patch().uri(BASE + "/cohorts/{id}/professors/{account}", cohort, ayudante.id())
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("role", "PROFESSOR"))
				.exchange().expectStatus().isOk().expectBody().jsonPath("$.role").isEqualTo("PROFESSOR");
		patch(ayudante.client(), cohort, Map.of("displayName", "Ahora sí")).expectStatus().isOk();

		docente.delete().uri(BASE + "/cohorts/{id}/professors/{account}", cohort, yo).exchange().expectStatus().isNoContent();
		ayudante.client().delete().uri(BASE + "/cohorts/{id}/professors/{account}", cohort, ayudante.id()).exchange()
				.expectStatus().isEqualTo(409);
		get(docente, "/cohorts/{id}", cohort).expectStatus().isForbidden();
		assertThat(oyente.about(cohort)).filteredOn(ProfessorUnassigned.class::isInstance).singleElement()
				.isInstanceOfSatisfying(ProfessorUnassigned.class, event -> {
					assertThat(event.organizationId()).isEqualTo(escuela.id());
					assertThat(event.accountId()).isEqualTo(yo);
				});
		assertThat(oyente.about(cohort)).filteredOn(ProfessorAssigned.class::isInstance).hasSize(2);
	}

	@Test
	void el_nombre_visible_no_se_repite_y_la_baja_lo_libera() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID materia = materia(docente, "Arte");
		Map<String, Object> pedido = cursos.nuevaCohorte(escuela, materia);
		pedido.put("displayName", "Arte 2027");
		UUID primera = id(crearCohorte(docente, pedido).expectStatus().isCreated());

		pedido.put("displayName", "ARTE_2027");
		crearCohorte(docente, pedido).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "name-taken").jsonPath("$.field").isEqualTo("displayName");

		docente.delete().uri(BASE + "/cohorts/{id}", primera).exchange().expectStatus().isNoContent();
		get(docente, "/cohorts/{id}", primera).expectStatus().isNotFound();
		crearCohorte(docente, pedido).expectStatus().isCreated();
	}

	/** Revisión de courses, H3: un nombre visible en hangul del largo máximo entra, al crear y al editar. */
	@Test
	void un_nombre_visible_en_hangul_del_largo_maximo_entra() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Map<String, Object> pedido = cursos.nuevaCohorte(escuela, materia(docente, "Coreano"));
		pedido.put("displayName", "한".repeat(200));
		UUID primera = id(crearCohorte(docente, pedido).expectStatus().isCreated());

		crearCohorte(docente, pedido).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "name-taken").jsonPath("$.field").isEqualTo("displayName");
		UUID segunda = cursos.cohorte(escuela, docente, materia(docente, "Coreano II"));
		patch(docente, segunda, Map.of("displayName", "글".repeat(200))).expectStatus().isOk();
		patch(docente, primera, Map.of("displayName", "글".repeat(200))).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.field").isEqualTo("displayName");
	}

	private void invalid(RestTestClient client, TestOrganization organization, UUID courseBase, Map<String, Object> changes) {
		Map<String, Object> body = cursos.nuevaCohorte(organization, courseBase);
		body.putAll(changes);
		crearCohorte(client, body).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
	}

	private static RestTestClient.ResponseSpec patch(RestTestClient client, UUID cohort, Map<String, Object> changes) {
		return client.patch().uri(BASE + "/cohorts/{id}", cohort)
				.contentType(MediaType.APPLICATION_JSON).body(changes).exchange();
	}

	private static RestTestClient.ResponseSpec code(RestTestClient client, UUID cohort, String code) {
		return client.put().uri(BASE + "/cohorts/{id}/invitation-code", cohort)
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("code", code)).exchange();
	}

	/**
	 * Registra los eventos de {@code courses} que llegan después del commit, como los recibiría otro
	 * módulo. Lo registra {@code PostgresTestConfiguration}: anidado con {@code @TestConfiguration}
	 * sería una segunda configuración de Spring.
	 */
	public static final class Oyente {

		private final List<Object> received = new CopyOnWriteArrayList<>();

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT,
				classes = {CohortActivated.class, CohortArchived.class, ProfessorAssigned.class,
						ProfessorUnassigned.class, StudentEnrolled.class, StudentUnenrolled.class})
		public void on(Object event) {
			received.add(event);
		}

		/** Los de esa cohorte, en el orden en que llegaron. */
		public List<Object> about(UUID cohortId) {
			return received.stream().filter(event -> cohortId.equals(cohortOf(event))).toList();
		}

		private static UUID cohortOf(Object event) {
			return switch (event) {
				case CohortActivated e -> e.cohortId();
				case CohortArchived e -> e.cohortId();
				case ProfessorAssigned e -> e.cohortId();
				case ProfessorUnassigned e -> e.cohortId();
				case StudentEnrolled e -> e.cohortId();
				case StudentUnenrolled e -> e.cohortId();
				default -> null;
			};
		}
	}
}
