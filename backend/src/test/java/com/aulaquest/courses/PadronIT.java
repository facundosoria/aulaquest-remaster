package com.aulaquest.courses;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
import com.aulaquest.testsupport.Consultas;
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
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Importar y ver la lista (padrón) de una cohorte. Los correos son de {@code example.com}. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class PadronIT {

	private static final String ROSTER = "/cohorts/{id}/roster";
	private static final String HEADER = "email,first_names,last_names,student_number\n";
	private static final int MAX_BYTES = 256 * 1024;

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	PadronIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void entran_las_filas_buenas_y_las_malas_vuelven_con_numero_y_codigo_sin_la_celda() {
		Aula aula = aula();
		aula.escuela().as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", List.of("example.com")))
				.exchange().expectStatus().isOk();
		// Como la guarda Excel en español: punto y coma y Windows-1252.
		String file = """
				email;first_names;last_names;student_number
				ana@example.com;Ana María;Núñez;L-1
				sinarroba;Mal;Correo;
				beto@example.com;Beto;Paz;
				ANA@example.com;Otra;Vez;
				carla@otro.test;Carla;Ajena;
				formula@example.com;=CMD();Paz;
				dario@example.com;Darío;Paz;
				elsa@example.com;Elsa;Paz;
				fede@example.com;Fede;Paz;
				gina@example.com;Gina;Paz;
				""";

		Map<String, Object> report = body(importar(aula.docente(), aula.cohort(),
				file.getBytes(Charset.forName("windows-1252"))).expectStatus().isOk());

		assertThat(report).containsEntry("rows", 10).containsEntry("added", 6).containsEntry("duplicated", 1)
				.containsEntry("rejected", 3);
		assertThat(errors(report)).containsExactly("3 email invalid_email", "5 email DUPLICATE",
				"6 email domain_not_allowed", "7 first_names FORMULA");
		assertThat(report.toString()).doesNotContain("sinarroba", "CMD", "carla", "ANA@");

		List<Map<String, Object>> list = items(get(aula.docente(), ROSTER + "?size=100", aula.cohort())
				.expectStatus().isOk());
		assertThat(list).hasSize(6).extracting(row -> row.get("email")).contains("ana@example.com", "dario@example.com");
		assertThat(list).filteredOn(row -> "ana@example.com".equals(row.get("email"))).singleElement()
				.satisfies(row -> assertThat(row).containsEntry("firstNames", "Ana María")
						.containsEntry("lastNames", "Núñez").containsEntry("studentNumber", "L-1")
						.containsEntry("status", "NOT_INVITED"));
	}

	@Test
	void los_dominios_permitidos_se_consultan_una_vez_por_archivo() {
		Aula aula = aula();
		Runnable two = () -> ensayarSinExigir(aula, filas(2)).expectStatus().isOk();
		Runnable forty = () -> ensayarSinExigir(aula, filas(40)).expectStatus().isOk();
		two.run();

		assertThat(Consultas.de(forty)).isEqualTo(Consultas.de(two));
	}

	@Test
	void lo_que_identity_rechaza_es_un_error_de_su_fila_y_los_topes_de_cada_dato_entran_justos() {
		Aula aula = aula();
		String hangul = "한".repeat(100);
		String longest = "a".repeat(243) + "@example.com";
		String number = "9".repeat(30);
		String file = HEADER
				+ longest + "," + hangul + ",Paz," + number + "\n"
				+ "juan@example.com,Juan (h),Paz,\n"
				+ "nulo@example.com,Nu\u0000lo,Paz,\n"
				+ "a" + longest + ",Ana,Paz,\n"
				+ "nombre@example.com," + hangul + "한,Paz,\n"
				+ "legajo@example.com,Ana,Paz," + number + "9\n"
				+ "bien@example.com,Ana,Paz,\n";

		Map<String, Object> report = body(importar(aula.docente(), aula.cohort(), file).expectStatus().isOk());

		assertThat(report).containsEntry("added", 2).containsEntry("rejected", 5);
		assertThat(errors(report)).containsExactly("3 first_names invalid_name", "4 first_names INVALID_CHARACTER",
				"5 email invalid_email", "6 first_names invalid_name", "7 student_number TOO_LONG");
		assertThat(jdbc.queryForList("select email from courses_roster_entry where cohort_id = ?", String.class,
				aula.cohort())).containsExactlyInAnyOrder(longest, "bien@example.com");
	}

	@Test
	void el_archivo_que_no_se_entiende_o_pasa_del_tope_no_deja_nada() {
		Aula aula = aula();
		for (String file : List.of("email,first_names\nana@example.com,Ana\n",
				"email,first_names,last_names,otra\na@example.com,A,B,C\n",
				"email,email,first_names,last_names\n", "", HEADER + "ana@example.com,\"Ana,Paz,\n",
				HEADER + "a@example.com,Ana,Paz,\n".repeat(1001))) {
			importar(aula.docente(), aula.cohort(), file).expectStatus().isBadRequest();
		}
		importar(aula.docente(), aula.cohort(), HEADER.getBytes(StandardCharsets.UTF_16)).expectStatus().isBadRequest();
		// El tope de la ruta: 256 KB justos llegan y se leen; un byte más, o más que el tope general, es 413.
		String row = HEADER + "justo@example.com,Ana,Paz,\n";
		String exact = row + " ".repeat(MAX_BYTES - row.length());
		importar(aula.docente(), aula.cohort(), exact + " ").expectStatus().isEqualTo(413);
		importar(aula.docente(), aula.cohort(), row + " ".repeat(3 * 1024 * 1024)).expectStatus().isEqualTo(413);
		aula.docente().post().uri(Cursos.BASE + ROSTER + "/import", aula.cohort()).contentType(MediaType.TEXT_PLAIN)
				.body(row).exchange().expectStatus().isEqualTo(415);
		assertThat(enLista(aula.cohort())).isZero();

		assertThat(body(importar(aula.docente(), aula.cohort(), exact).expectStatus().isOk()))
				.containsEntry("added", 1);
	}

	@Test
	void subirlo_dos_veces_no_agrega_y_el_ensayo_informa_lo_mismo_sin_guardar() {
		Aula aula = aula();
		String file = HEADER + "ana@example.com,Ana,Paz,1\nbeto@example.com,Beto,Paz,\n";

		Map<String, Object> rehearsal = body(ensayar(aula, file));
		assertThat(enLista(aula.cohort())).isZero();
		assertThat(body(importar(aula.docente(), aula.cohort(), file).expectStatus().isOk())).isEqualTo(rehearsal)
				.containsEntry("added", 2);

		Map<String, Object> again = body(importar(aula.docente(), aula.cohort(), file).expectStatus().isOk());
		assertThat(again).containsEntry("added", 0).containsEntry("duplicated", 2);
		assertThat(errors(again)).containsExactly("2 email ALREADY_IN_ROSTER", "3 email ALREADY_IN_ROSTER");
		// El legajo de otra persona de la lista: se informa y la que estaba no cambia.
		Map<String, Object> number = body(importar(aula.docente(), aula.cohort(), HEADER
				+ "carla@example.com,Carla,Paz,1\nANA@example.com,Cambiada,Paz,7\n").expectStatus().isOk());
		assertThat(errors(number)).containsExactly("2 student_number ALREADY_IN_ROSTER", "3 email ALREADY_IN_ROSTER");
		assertThat(jdbc.queryForList("select first_names || ' ' || coalesce(student_number, '-') "
				+ "from courses_roster_entry where cohort_id = ? order by email", String.class, aula.cohort()))
				.containsExactly("Ana 1", "Beto -");
	}

	@Test
	void la_lista_llega_a_350_tambien_con_dos_cargas_a_la_vez() throws Exception {
		Aula aula = aula();
		llenar(aula.cohort(), 349);
		String two = HEADER + "una@example.com,Ana,Paz,\notra@example.com,Ana,Paz,\n";
		importar(aula.docente(), aula.cohort(), two).expectStatus().isEqualTo(409);
		ensayarSinExigir(aula, two).expectStatus().isEqualTo(409);
		assertThat(enLista(aula.cohort())).isEqualTo(349);

		List<Integer> statuses = whileHolding(aula.cohort(),
				() -> estado(importar(aula.docente(), aula.cohort(), HEADER + "una@example.com,Ana,Paz,\n")),
				() -> estado(importar(aula.docente(), aula.cohort(), HEADER + "otra@example.com,Ana,Paz,\n")));

		assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		assertThat(enLista(aula.cohort())).isEqualTo(350);
	}

	@Test
	void carga_quien_resuelve_inscripciones_y_ve_quien_las_ve() {
		Aula aula = aula();
		String file = HEADER + "ana@example.com,Ana,Paz,\n";
		Cursos.Cuenta reader = cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Lectora");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", reader.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();
		Cursos.Cuenta stranger = cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Ajena");
		TestOrganization other = organizations.create();

		for (RestTestClient client : List.of(reader.client(), stranger.client(), aula.escuela().as(Role.STUDENT),
				aula.escuela().as(Role.GESTOR))) {
			importar(client, aula.cohort(), file).expectStatus().isForbidden();
			// Quien no puede cargar no se entera de qué está mal en su archivo.
			importar(client, aula.cohort(), "cualquier cosa").expectStatus().isForbidden();
		}
		importar(other.as(Role.ADMIN), aula.cohort(), file).expectStatus().isNotFound();
		get(other.as(Role.ADMIN), ROSTER, aula.cohort()).expectStatus().isNotFound();
		get(stranger.client(), ROSTER, aula.cohort()).expectStatus().isForbidden();
		get(aula.escuela().as(Role.STUDENT), ROSTER, aula.cohort()).expectStatus().isForbidden();
		assertThat(enLista(aula.cohort())).isZero();

		importar(aula.escuela().as(Role.ADMIN), aula.cohort(), file).expectStatus().isOk();
		assertThat(items(get(reader.client(), ROSTER, aula.cohort()).expectStatus().isOk())).hasSize(1);
		assertThat(items(get(reader.client(), ROSTER + "?status=INVITED", aula.cohort()).expectStatus().isOk()))
				.isEmpty();
		assertThat(items(get(reader.client(), ROSTER + "?status=NOT_INVITED", aula.cohort()).expectStatus().isOk()))
				.hasSize(1);
		get(reader.client(), ROSTER + "?size=101", aula.cohort()).expectStatus().isBadRequest();

		post(aula.docente(), "/cohorts/{id}/archive", Map.of(), aula.cohort()).expectStatus().isOk();
		importar(aula.docente(), aula.cohort(), file).expectStatus().isEqualTo(409);
		assertThat(items(get(aula.docente(), ROSTER, aula.cohort()).expectStatus().isOk())).hasSize(1);
	}

	/** Se archiva mientras la carga espera la cohorte: no entra nada. */
	@Test
	void una_cohorte_que_se_archiva_mientras_la_carga_espera_no_recibe_filas() throws Exception {
		Aula aula = aula();

		assertThat(whileHolding("update courses_cohort set status = 'ARCHIVED' where id = ?", aula.cohort(),
				() -> estado(importar(aula.docente(), aula.cohort(), HEADER + "ana@example.com,Ana,Paz,\n"))))
				.containsExactly(409);
		assertThat(enLista(aula.cohort())).isZero();
	}

	@Test
	void ni_el_correo_ni_el_nombre_ni_el_legajo_quedan_en_el_log(CapturedOutput output) throws Exception {
		Aula aula = aula();
		String file = HEADER + "reservada@example.com,Nombrereservado,Apellidoreservado,legajoreservado\n"
				+ "mal reservada,Nombrereservado (h),Apellidoreservado,legajoreservado\n";
		importar(aula.docente(), aula.cohort(), file).expectStatus().isOk();
		importar(aula.docente(), aula.cohort(), file).expectStatus().isOk();
		get(aula.docente(), ROSTER, aula.cohort()).expectStatus().isOk();
		importar(aula.docente(), aula.cohort(), file + "\"sin cerrar reservada").expectStatus().isBadRequest();
		llenar(aula.cohort(), 350);
		importar(aula.docente(), aula.cohort(), HEADER + "reservada2@example.com,Nombrereservado,Apellidoreservado,\n")
				.expectStatus().isEqualTo(409);

		assertThat(output.getAll()).doesNotContainIgnoringCase("reservad");
	}

	/** Un archivo con tantas filas buenas. */
	private static String filas(int cuantas) {
		StringBuilder file = new StringBuilder(HEADER);
		for (int i = 0; i < cuantas; i++) {
			file.append("f").append(i).append("@example.com,Ana,Paz,\n");
		}
		return file.toString();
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

	private static RestTestClient.ResponseSpec importar(RestTestClient client, UUID cohort, String file) {
		return importar(client, cohort, file.getBytes(StandardCharsets.UTF_8));
	}

	private static RestTestClient.ResponseSpec importar(RestTestClient client, UUID cohort, byte[] file) {
		return client.post().uri(Cursos.BASE + ROSTER + "/import", cohort)
				.contentType(MediaType.parseMediaType("text/csv")).body(file).exchange();
	}

	private static RestTestClient.ResponseSpec ensayarSinExigir(Aula aula, String file) {
		return aula.docente().post().uri(Cursos.BASE + ROSTER + "/import?dryRun=true", aula.cohort())
				.contentType(MediaType.parseMediaType("text/csv")).body(file.getBytes(StandardCharsets.UTF_8))
				.exchange();
	}

	private static RestTestClient.ResponseSpec ensayar(Aula aula, String file) {
		return ensayarSinExigir(aula, file).expectStatus().isOk();
	}

	@SuppressWarnings("unchecked")
	private static List<String> errors(Map<String, Object> report) {
		return ((List<Map<String, Object>>) report.get("errors")).stream()
				.map(error -> error.get("row") + " " + error.get("field") + " " + error.get("code"))
				.toList();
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

	@SafeVarargs
	private List<Integer> whileHolding(UUID cohort, Callable<Integer>... requests) throws Exception {
		return whileHolding("select id from courses_cohort where id = ? for update", cohort, requests);
	}

	/** Toma la cohorte, larga los pedidos hasta que todos la esperen y la suelta. */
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
