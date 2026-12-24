package com.aulaquest.courses;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Agregar y borrar filas de la lista de a una. Los correos son de {@code example.com}. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class PadronDeAUnoIT {

	private static final String ROSTER = "/cohorts/{id}/roster";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	PadronDeAUnoIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void entra_normalizada_y_lo_que_no_sirve_en_el_archivo_tampoco_sirve_a_mano() {
		Aula aula = aula();

		Map<String, Object> added = body(agregar(aula, "  ANA@Example.com ", "Ana   María", "Paz", " 12 ")
				.expectStatus().isCreated());
		assertThat(added).containsEntry("email", "ana@example.com").containsEntry("firstNames", "Ana María")
				.containsEntry("studentNumber", "12").containsEntry("status", "NOT_INVITED");

		rechaza(agregar(aula, "beto@example.com", "Juan (h)", "Paz", null), 400, "first_names invalid_name");
		rechaza(agregar(aula, "beto@example.com", "=1+1", "Paz", null), 400, "first_names FORMULA");
		// El nulo lo corta antes la aplicación entera, con su propio error.
		agregar(aula, "beto@example.com", "Be\u0000to", "Paz", null).expectStatus().isBadRequest();
		rechaza(agregar(aula, "beto@example.com", "Be\u0007to", "Paz", null), 400, "first_names INVALID_CHARACTER");
		rechaza(agregar(aula, "sinarroba", "Beto", "Paz", null), 400, "email invalid_email");
		rechaza(agregar(aula, "beto@example.com", "Beto", "Paz", "9".repeat(31)), 400, "student_number TOO_LONG");
		rechaza(agregar(aula, null, "Beto", null, null), 400, "email REQUIRED", "last_names REQUIRED");
		aula.escuela().as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", List.of("example.com")))
				.exchange().expectStatus().isOk();
		rechaza(agregar(aula, "beto@otro.test", "Beto", "Paz", null), 400, "email domain_not_allowed");

		rechaza(agregar(aula, "Ana@example.com", "Otra", "Persona", null), 409, "email ALREADY_IN_ROSTER");
		rechaza(agregar(aula, "beto@example.com", "Beto", "Paz", "12"), 409, "student_number ALREADY_IN_ROSTER");
		assertThat(enLista(aula.cohort())).isEqualTo(1);
		agregar(aula, "beto@example.com", "Beto", "Paz", "").expectStatus().isCreated();
	}

	@Test
	void la_lista_llega_a_350_tambien_con_dos_altas_a_la_vez() throws Exception {
		Aula aula = aula();
		llenar(aula.cohort(), 349);

		List<Integer> statuses = whileHolding("select id from courses_cohort where id = ? for update", aula.cohort(),
				() -> estado(agregar(aula, "una@example.com", "Ana", "Paz", null)),
				() -> estado(agregar(aula, "otra@example.com", "Ana", "Paz", null)));

		assertThat(statuses).containsExactlyInAnyOrder(201, 409);
		assertThat(enLista(aula.cohort())).isEqualTo(350);
		agregar(aula, "tercera@example.com", "Ana", "Paz", null).expectStatus().isEqualTo(409);
	}

	@Test
	void borra_una_fila_sin_usar_y_una_usada_es_409() {
		Aula aula = aula();
		UUID free = fila(aula, "libre@example.com");
		UUID enrolled = fila(aula, "inscripta@example.com");
		UUID claimed = fila(aula, "tomada@example.com");
		jdbc.update("update courses_roster_entry set status = 'ENROLLED' where id = ?", enrolled);
		jdbc.update("update courses_roster_entry set account_id = ? where id = ?", UUID.randomUUID(), claimed);

		borrar(aula.docente(), aula.cohort(), enrolled).expectStatus().isEqualTo(409);
		borrar(aula.docente(), aula.cohort(), claimed).expectStatus().isEqualTo(409);
		borrar(aula.docente(), aula.cohort(), free).expectStatus().isNoContent();
		borrar(aula.docente(), aula.cohort(), free).expectStatus().isNotFound();

		assertThat(enLista(aula.cohort())).isEqualTo(2);
		agregar(aula, "libre@example.com", "Ana", "Paz", null).expectStatus().isCreated();
	}

	/** Quien usa una fila toma antes la cohorte: el borrado espera y ya la ve usada. */
	@Test
	void una_fila_que_se_usa_mientras_el_borrado_espera_no_se_borra() throws Exception {
		Aula aula = aula();
		UUID entry = fila(aula, "ana@example.com");

		assertThat(whileHolding("""
				with taken as (select id from courses_cohort where id = ? for update)
				update courses_roster_entry set status = 'ENROLLED' where cohort_id in (select id from taken)""",
				aula.cohort(), () -> estado(borrar(aula.docente(), aula.cohort(), entry))))
				.containsExactly(409);
		assertThat(enLista(aula.cohort())).isEqualTo(1);
	}

	@Test
	void agrega_y_borra_solo_quien_carga_la_lista_y_no_en_una_archivada() {
		Aula aula = aula();
		UUID entry = fila(aula, "ana@example.com");
		Cursos.Activa other = cursos().cohorteActiva(aula.escuela(), aula.docente());
		Cursos.Cuenta reader = cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Lectora");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", reader.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();
		TestOrganization foreign = organizations.create();
		Map<String, Object> person = persona("beto@example.com", "Beto", "Paz", null);

		for (RestTestClient client : List.of(reader.client(), aula.escuela().as(Role.STUDENT),
				aula.escuela().as(Role.GESTOR))) {
			post(client, ROSTER, person, aula.cohort()).expectStatus().isForbidden();
			borrar(client, aula.cohort(), entry).expectStatus().isForbidden();
		}
		post(foreign.as(Role.ADMIN), ROSTER, person, aula.cohort()).expectStatus().isNotFound();
		borrar(foreign.as(Role.ADMIN), aula.cohort(), entry).expectStatus().isNotFound();
		// La fila de otra cohorte no se borra por esta.
		borrar(aula.docente(), other.id(), entry).expectStatus().isNotFound();

		post(aula.docente(), "/cohorts/{id}/archive", Map.of(), aula.cohort()).expectStatus().isOk();
		post(aula.docente(), ROSTER, person, aula.cohort()).expectStatus().isEqualTo(409);
		borrar(aula.docente(), aula.cohort(), entry).expectStatus().isEqualTo(409);
		assertThat(enLista(aula.cohort())).isEqualTo(1);
	}

	@Test
	void ni_los_datos_de_la_persona_ni_un_cuerpo_roto_quedan_en_el_log(CapturedOutput output) {
		Aula aula = aula();
		agregar(aula, "reservada@example.com", "Nombrereservado", "Apellidoreservado", "legajoreservado")
				.expectStatus().isCreated();
		agregar(aula, "reservada@example.com", "Nombrereservado", "Paz", null).expectStatus().isEqualTo(409);
		agregar(aula, "mal reservada", "Nombrereservado (h)", "Paz", null).expectStatus().isBadRequest();
		aula.docente().post().uri(Cursos.BASE + ROSTER, aula.cohort()).contentType(MediaType.APPLICATION_JSON)
				.body("{\"email\":\"reservada@example.com\",\"firstNames\":Nombrereservado").exchange()
				.expectStatus().isBadRequest();

		assertThat(output.getAll()).doesNotContainIgnoringCase("reservad");
	}

	private record Aula(TestOrganization escuela, RestTestClient docente, Cursos.Activa activa) {
		UUID cohort() {
			return activa.id();
		}
	}

	private Aula aula() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		return new Aula(escuela, docente, cursos().cohorteActiva(escuela, docente));
	}

	private Cursos cursos() {
		return new Cursos(accounts, settings, http);
	}

	private static Map<String, Object> persona(String email, String firstNames, String lastNames,
			String studentNumber) {
		Map<String, Object> person = new HashMap<>();
		person.put("email", email);
		person.put("firstNames", firstNames);
		person.put("lastNames", lastNames);
		person.put("studentNumber", studentNumber);
		return person;
	}

	private static RestTestClient.ResponseSpec agregar(Aula aula, String email, String firstNames, String lastNames,
			String studentNumber) {
		return post(aula.docente(), ROSTER, persona(email, firstNames, lastNames, studentNumber), aula.cohort());
	}

	private static UUID fila(Aula aula, String email) {
		return Cursos.id(agregar(aula, email, "Ana", "Paz", null).expectStatus().isCreated());
	}

	private static RestTestClient.ResponseSpec borrar(RestTestClient client, UUID cohort, UUID entry) {
		return client.delete().uri(Cursos.BASE + ROSTER + "/{entry}", cohort, entry).exchange();
	}

	@SuppressWarnings("unchecked")
	private static void rechaza(RestTestClient.ResponseSpec response, int status, String... errors) {
		Map<String, Object> problem = body(response.expectStatus().isEqualTo(status));
		assertThat((List<Map<String, Object>>) problem.get("errors"))
				.extracting(error -> error.get("field") + " " + error.get("code")).containsExactly(errors);
	}

	private static int estado(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	private int enLista(UUID cohort) {
		return jdbc.queryForObject("select count(*) from courses_roster_entry where cohort_id = ?", Integer.class,
				cohort);
	}

	private void llenar(UUID cohort, int hasta) {
		jdbc.update("""
				insert into courses_roster_entry (id, version, organization_id, cohort_id, email, first_names,
				    last_names, status, created_by, created_at)
				select gen_random_uuid(), 0, organization_id, id, 'relleno' || n || '@example.com', 'Ana', 'Paz',
				    'NOT_INVITED', created_by, now()
				from courses_cohort, generate_series(1, ?) n where id = ?""",
				hasta - enLista(cohort), cohort);
	}

	/** Corre {@code sql} sin confirmar, larga los pedidos hasta que todos esperen la cohorte y confirma. */
	@SafeVarargs
	private List<Integer> whileHolding(String sql, UUID cohort, Callable<Integer>... requests) throws Exception {
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(requests.length + 1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.execute(sql.replace("?", "'" + cohort + "'"));
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<Integer>> responses = new ArrayList<>();
			for (Callable<Integer> request : requests) {
				responses.add(threads.submit(request));
				for (int i = 0; i < 200 && waiting() < responses.size(); i++) {
					Thread.sleep(25);
				}
				assertThat(waiting()).as("pedidos esperando la cohorte").isEqualTo(responses.size());
			}
			release.countDown();
			holder.get(20, TimeUnit.SECONDS);
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> response : responses) {
				statuses.add(response.get(20, TimeUnit.SECONDS));
			}
			return statuses;
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private int waiting() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%courses_cohort%'", Integer.class);
	}
}
