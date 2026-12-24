package com.aulaquest.courses;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Quien está en la lista de la cohorte queda validado al confirmar. Criterios 15 a 18. */
@IntegrationTest
class InscripcionConPadronIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final CohortesIT.Oyente oyente;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	InscripcionConPadronIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, CohortesIT.Oyente oyente, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.oyente = oyente;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void ve_la_cohorte_que_lo_espera_y_al_confirmar_queda_validado_con_el_legajo_de_la_lista() {
		Aula aula = aula();
		Alumno alumno = alumno(aula, "Espera");
		setStatus(alumno.id(), "PENDING_COURSE");
		UUID entry = enLista(aula, alumno.email(), "L-100");

		assertThat(esperan(alumno)).singleElement().satisfies(cohorte -> assertThat(cohorte)
				.containsEntry("cohortId", aula.cohort().id().toString())
				.containsEntry("invitationCode", aula.cohort().code()).containsEntry("studentNumber", "L-100")
				.containsKeys("name", "startDate", "endDate"));

		Map<String, Object> inscripcion = body(confirmar(alumno, aula, "OTRO-LEGAJO").expectStatus().isCreated());

		assertThat(inscripcion).containsEntry("status", "VALIDATED").containsEntry("type", "ROSTER")
				.containsEntry("studentNumber", "L-100");
		assertThat(statusOf(alumno.id())).isEqualTo("ACTIVE");
		assertThat(oyente.about(aula.cohort().id())).filteredOn(StudentEnrolled.class::isInstance).singleElement()
				.isInstanceOfSatisfying(StudentEnrolled.class, event -> {
					assertThat(event.accountId()).isEqualTo(alumno.id());
					assertThat(event.enrollmentId()).hasToString((String) inscripcion.get("id"));
				});
		// Ya la cursa: la ve, la fila quedó usada y no se borra, y no hay nada más que confirmar.
		get(alumno.client(), "/cohorts/{id}", aula.cohort().id()).expectStatus().isOk();
		assertThat(fila(entry)).isEqualTo("ENROLLED " + alumno.id());
		aula.docente().delete().uri(Cursos.BASE + "/cohorts/{id}/roster/{entry}", aula.cohort().id(), entry)
				.exchange().expectStatus().isEqualTo(409);
		assertThat(esperan(alumno)).isEmpty();
	}

	@Test
	void sin_legajo_en_la_lista_lo_escribe_al_confirmar() {
		Aula aula = aula();
		Alumno alumno = alumno(aula, "SinLegajo");
		enLista(aula, alumno.email(), null);

		assertThat(esperan(alumno)).singleElement()
				.satisfies(cohorte -> assertThat(cohorte.get("studentNumber")).isNull());
		confirmar(alumno, aula, null).expectStatus().isBadRequest();
		assertThat(body(confirmar(alumno, aula, " 77 ").expectStatus().isCreated()))
				.containsEntry("status", "VALIDATED").containsEntry("studentNumber", "77");
	}

	@Test
	void fuera_de_la_lista_queda_pendiente_aunque_coincida_el_legajo() {
		Aula aula = aula();
		Alumno alumno = alumno(aula, "Afuera");
		UUID entry = enLista(aula, "otra-persona@example.com", "L-200");
		// Estar en la lista de otra cohorte tampoco vale.
		Aula otra = new Aula(aula.escuela(), aula.docente(),
				cursos.cohorteActiva(aula.escuela(), aula.docente()));
		enLista(otra, alumno.email(), "L-200");

		assertThat(body(confirmar(alumno, aula, "L-200").expectStatus().isCreated()))
				.containsEntry("status", "PENDING").containsEntry("type", "INVITATION_CODE");
		assertThat(fila(entry)).startsWith("NOT_INVITED");
		assertThat(oyente.about(aula.cohort().id())).noneMatch(StudentEnrolled.class::isInstance);
		assertThat(esperan(alumno)).extracting(cohorte -> cohorte.get("cohortId"))
				.containsExactly(otra.cohort().id().toString());
	}

	@Test
	void una_fila_usada_por_otra_cuenta_o_un_alumno_retirado_no_se_validan_solos() {
		Aula aula = aula();
		Alumno heredero = alumno(aula, "Heredero");
		UUID used = enLista(aula, heredero.email(), "L-300");
		jdbc.update("update courses_roster_entry set account_id = ?, status = 'ENROLLED' where id = ?",
				UUID.randomUUID(), used);
		Alumno retirado = alumno(aula, "Retirado");
		UUID first = id(confirmar(retirado, aula, "301").expectStatus().isCreated());
		post(aula.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), first).expectStatus().isOk();
		post(aula.docente(), "/enrollments/{id}/withdraw", Map.of("reason", "Se fue"), first).expectStatus().isOk();
		UUID unused = enLista(aula, retirado.email(), "L-302");

		assertThat(esperan(heredero)).isEmpty();
		assertThat(esperan(retirado)).isEmpty();
		assertThat(body(confirmar(heredero, aula, "303").expectStatus().isCreated())).containsEntry("status", "PENDING");
		assertThat(body(confirmar(retirado, aula, "304").expectStatus().isCreated())).containsEntry("status", "PENDING")
				.containsEntry("studentNumber", "304");
		assertThat(fila(unused)).startsWith("NOT_INVITED");
	}

	@Test
	void con_la_cohorte_llena_o_fuera_de_fecha_sigue_siendo_409_y_la_fila_queda_sin_usar() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Map<String, Object> chica = cursos.nuevaCohorte(escuela, materia(docente, "Chica"));
		chica.put("maxStudents", 1);
		Aula aula = new Aula(escuela, docente, activar(docente, chica));
		confirmar(alumno(aula, "Primero"), aula, "1").expectStatus().isCreated();
		Alumno tarde = alumno(aula, "Tarde");
		UUID entry = enLista(aula, tarde.email(), "L-400");

		confirmar(tarde, aula, null).expectStatus().isEqualTo(409);
		assertThat(esperan(tarde)).isEmpty();

		Map<String, Object> cerrada = cursos.nuevaCohorte(escuela, materia(docente, "Cerrada"));
		cerrada.put("enrollmentStartDate", cursos.hoy(escuela).plusDays(2).toString());
		Aula fuera = new Aula(escuela, docente, activar(docente, cerrada));
		UUID later = enLista(fuera, tarde.email(), "L-401");
		confirmar(tarde, fuera, null).expectStatus().isEqualTo(409);
		assertThat(esperan(tarde)).isEmpty();
		assertThat(List.of(fila(entry), fila(later))).allMatch(fila -> fila.startsWith("NOT_INVITED"));
	}

	@Test
	void si_el_legajo_de_la_lista_ya_lo_usa_otro_es_409_hasta_que_el_docente_lo_resuelva() {
		Aula aula = aula();
		UUID intruso = id(confirmar(alumno(aula, "Intruso"), aula, "L-500").expectStatus().isCreated());
		Alumno alumno = alumno(aula, "Legitimo");
		enLista(aula, alumno.email(), "L-500");

		// No se le ofrece confirmar lo que daría 409, y la respuesta vacía no dice por qué.
		assertThat(esperan(alumno)).isEmpty();
		confirmar(alumno, aula, "501").expectStatus().isEqualTo(409);

		post(aula.docente(), "/enrollments/{id}/reject", Map.of("reason", "No es"), intruso).expectStatus().isOk();
		assertThat(esperan(alumno)).hasSize(1);
		assertThat(body(confirmar(alumno, aula, null).expectStatus().isCreated()))
				.containsEntry("status", "VALIDATED").containsEntry("studentNumber", "L-500");
	}

	@Test
	void con_una_inscripcion_pendiente_o_aprobada_a_mano_no_se_le_ofrece_confirmar() {
		Aula aula = aula();
		Alumno alumno = alumno(aula, "Anotado");
		UUID enrollment = id(confirmar(alumno, aula, "550").expectStatus().isCreated());
		UUID unused = enLista(aula, alumno.email(), "L-550");

		assertThat(esperan(alumno)).isEmpty();
		post(aula.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		assertThat(esperan(alumno)).isEmpty();
		assertThat(fila(unused)).startsWith("NOT_INVITED");
	}

	@Test
	void la_lista_de_otra_organizacion_con_el_mismo_correo_no_cuenta() {
		Aula aula = aula();
		Alumno alumno = alumno(aula, "Vecino");
		Aula ajena = aula();
		enLista(ajena, alumno.email(), "L-600");

		assertThat(esperan(alumno)).isEmpty();
		assertThat(body(confirmar(alumno, aula, "601").expectStatus().isCreated())).containsEntry("status", "PENDING");
	}

	@Test
	void dos_confirmaciones_a_la_vez_dejan_una_inscripcion() throws Exception {
		Aula aula = aula();
		Alumno alumno = alumno(aula, "Doble");
		enLista(aula, alumno.email(), "L-700");
		Callable<Integer> confirmation = () -> estado(confirmar(alumno, aula, null));

		List<Integer> statuses = whileHolding("select id from courses_cohort where id = ? for update",
				aula.cohort().id(), confirmation, confirmation);

		assertThat(statuses).containsExactlyInAnyOrder(201, 409);
		assertThat(inscripciones(alumno.id())).isOne();
		assertThat(oyente.about(aula.cohort().id())).filteredOn(StudentEnrolled.class::isInstance).hasSize(1);
	}

	@Test
	void si_deja_de_ser_alumno_mientras_confirma_no_queda_inscripto() throws Exception {
		Aula aula = aula();
		Alumno alumno = alumno(aula, "Ascendido");
		UUID entry = enLista(aula, alumno.email(), "L-800");

		List<Integer> statuses = whileHolding("update identity_account set role = 'PROFESSOR' where id = ?",
				alumno.id(), () -> estado(confirmar(alumno, aula, null)));

		assertThat(statuses).containsExactly(409);
		assertThat(inscripciones(alumno.id())).isZero();
		assertThat(fila(entry)).startsWith("NOT_INVITED");
		assertThat(oyente.about(aula.cohort().id())).noneMatch(StudentEnrolled.class::isInstance);
	}

	private record Aula(TestOrganization escuela, RestTestClient docente, Cursos.Activa cohort) {
	}

	private record Alumno(UUID id, String email, RestTestClient client) {
	}

	private Aula aula() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		return new Aula(escuela, docente, cursos.cohorteActiva(escuela, docente));
	}

	private Alumno alumno(Aula aula, String apellido) {
		Cursos.Cuenta cuenta = cursos.cuenta(aula.escuela(), Role.STUDENT, apellido);
		return new Alumno(cuenta.id(),
				jdbc.queryForObject("select email from identity_account where id = ?", String.class, cuenta.id()),
				cuenta.client());
	}

	private static Cursos.Activa activar(RestTestClient docente, Map<String, Object> cohort) {
		UUID created = id(Cursos.crearCohorte(docente, cohort).expectStatus().isCreated());
		String code = (String) body(docente.post().uri(Cursos.BASE + "/cohorts/{id}/activate", created).exchange()
				.expectStatus().isOk()).get("invitationCode");
		return new Cursos.Activa(created, code);
	}

	private static UUID enLista(Aula aula, String email, String studentNumber) {
		Map<String, Object> row = new HashMap<>(Map.of("email", email, "firstNames", "Persona", "lastNames", "Listada"));
		row.put("studentNumber", studentNumber);
		return id(post(aula.docente(), "/cohorts/{id}/roster", row, aula.cohort().id()).expectStatus().isCreated());
	}

	private static RestTestClient.ResponseSpec confirmar(Alumno alumno, Aula aula, String studentNumber) {
		Map<String, Object> request = new HashMap<>(Map.of("invitationCode", aula.cohort().code()));
		request.put("studentNumber", studentNumber);
		return post(alumno.client(), "/enrollments", request);
	}

	private static List<Map<String, Object>> esperan(Alumno alumno) {
		return get(alumno.client(), "/enrollments/available").expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody();
	}

	private String fila(UUID entry) {
		return jdbc.queryForObject(
				"select status || ' ' || coalesce(account_id::text, '') from courses_roster_entry where id = ?",
				String.class, entry).strip();
	}

	private int inscripciones(UUID account) {
		return jdbc.queryForObject("select count(*) from courses_enrollment where account_id = ?", Integer.class,
				account);
	}

	private String statusOf(UUID account) {
		return jdbc.queryForObject("select status from identity_account where id = ?", String.class, account);
	}

	private void setStatus(UUID account, String status) {
		jdbc.update("update identity_account set status = ? where id = ?", status, account);
	}

	private static int estado(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	/**
	 * Toma la fila con {@code sql} sin confirmar, larga los pedidos, espera a que queden frenados y confirma.
	 */
	@SafeVarargs
	private List<Integer> whileHolding(String sql, UUID row, Callable<Integer>... requests) throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(requests.length);
		try {
			List<Future<Integer>> pending = transaction.execute(tx -> {
				if (sql.startsWith("select")) {
					jdbc.queryForList(sql, row);
				} else {
					jdbc.update(sql, row);
				}
				List<Future<Integer>> sent = Arrays.stream(requests).map(threads::submit).toList();
				for (int i = 0; i < 200 && waiting() < requests.length; i++) {
					try {
						Thread.sleep(50);
					} catch (InterruptedException e) {
						throw new IllegalStateException(e);
					}
				}
				assertThat(waiting()).as("pedidos frenados").isGreaterThanOrEqualTo(requests.length);
				return sent;
			});
			return List.copyOf(pending.stream().map(request -> {
				try {
					return request.get(30, TimeUnit.SECONDS);
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			}).toList());
		} finally {
			threads.shutdownNow();
		}
	}

	private int waiting() {
		return jdbc.queryForObject(
				"select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
				Integer.class);
	}
}
