package com.aulaquest.courses;

import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Las secciones del material: quién las ve y las cambia, sus topes y sus carreras. */
@IntegrationTest
class SeccionesIT {

	private static final String LIST = "/cohorts/{id}/sections";
	private static final String ONE = "/sections/{id}";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	SeccionesIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void nace_oculta_para_el_alumno_no_existe_hasta_que_se_hace_visible() {
		Aula aula = aula();
		RestTestClient alumno = inscripto(aula, "APPROVED");
		Map<String, Object> primera = body(post(aula.docente(), LIST,
				Map.of("title", "Unidad 1", "description", "Para empezar", "visible", true), aula.cohort())
				.expectStatus().isCreated());
		assertThat(primera).containsEntry("visible", false).containsEntry("version", 0);
		UUID uno = UUID.fromString((String) primera.get("id"));
		UUID dos = crear(aula, "Unidad 2");

		assertThat(titulos(alumno, aula.cohort())).isEmpty();
		get(alumno, ONE, uno).expectStatus().isNotFound();
		assertThat(titulos(aula.docente(), aula.cohort())).containsExactly("Unidad 1", "Unidad 2");

		editar(aula.docente(), dos, "Unidad 2", true, 0).expectStatus().isOk();
		editar(aula.docente(), uno, "Unidad 1", true, 0).expectStatus().isOk().expectBody().jsonPath("$.version")
				.isEqualTo(1);
		assertThat(titulos(alumno, aula.cohort())).containsExactly("Unidad 1", "Unidad 2");
		get(alumno, ONE, uno).expectStatus().isOk().expectBody().jsonPath("$.title").isEqualTo("Unidad 1");

		editar(aula.docente(), uno, "Unidad 1", false, 1).expectStatus().isOk();
		assertThat(titulos(alumno, aula.cohort())).containsExactly("Unidad 2");
		get(alumno, ONE, uno).expectStatus().isNotFound();

		// La nueva va al final aunque se haya borrado una del medio.
		borrar(aula.docente(), uno).expectStatus().isNoContent();
		get(aula.docente(), ONE, uno).expectStatus().isNotFound();
		crear(aula, "Unidad 3");
		assertThat(titulos(aula.docente(), aula.cohort())).containsExactly("Unidad 2", "Unidad 3");
	}

	@Test
	void el_material_lo_ven_quienes_cursan_o_dan_la_cohorte_y_lo_cambia_quien_la_escribe() {
		Aula aula = aula();
		UUID seccion = crear(aula, "Unidad 1");
		Cursos cursos = cursos();
		Cursos.Cuenta lectura = cursos.cuenta(aula.escuela(), Role.PROFESSOR, "Lectura");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", lectura.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();

		// El de solo lectura ve también las ocultas y no escribe.
		assertThat(titulos(lectura.client(), aula.cohort())).containsExactly("Unidad 1");
		get(lectura.client(), ONE, seccion).expectStatus().isOk();
		noEscribe(lectura.client(), aula.cohort(), seccion);

		RestTestClient admin = aula.escuela().as(Role.ADMIN);
		assertThat(titulos(admin, aula.cohort())).containsExactly("Unidad 1");
		editar(admin, seccion, "Unidad 1", true, 0).expectStatus().isOk();

		RestTestClient otraCohorte = cursos.cuenta(aula.escuela(), Role.STUDENT, "Otra").client();
		Cursos.Activa ajena = cursos.cohorteActiva(aula.escuela(), admin);
		inscribir(admin, ajena, otraCohorte, "APPROVED");
		for (RestTestClient fuera : List.of(inscripto(aula, "PENDING"), inscripto(aula, "WITHDRAWN"), otraCohorte,
				cursos.cuenta(aula.escuela(), Role.PROFESSOR, "Sinpapel").client(),
				cursos.cuenta(aula.escuela(), Role.GESTOR, "Gestora").client())) {
			get(fuera, LIST, aula.cohort()).expectStatus().isForbidden();
			get(fuera, ONE, seccion).expectStatus().isForbidden();
			noEscribe(fuera, aula.cohort(), seccion);
		}
		noEscribe(inscripto(aula, "APPROVED"), aula.cohort(), seccion);

		TestOrganization otra = organizations.create();
		for (Role role : List.of(Role.ADMIN, Role.PROFESSOR, Role.STUDENT)) {
			get(otra.as(role), LIST, aula.cohort()).expectStatus().isNotFound();
			get(otra.as(role), ONE, seccion).expectStatus().isNotFound();
		}
		crearComo(otra.as(Role.ADMIN), aula.cohort()).expectStatus().isNotFound();
		editar(otra.as(Role.ADMIN), seccion, "Ajena", true, 1).expectStatus().isNotFound();
		borrar(otra.as(Role.ADMIN), seccion).expectStatus().isNotFound();

		assertThat(titulos(aula.docente(), aula.cohort())).containsExactly("Unidad 1");
	}

	@Test
	void quien_daba_la_cohorte_y_hoy_es_alumno_no_ve_ni_cambia_su_material() {
		Aula aula = aula();
		UUID seccion = crear(aula, "Unidad 1");
		UUID ex = aula.escuela().user(Role.PROFESSOR).id();
		post(aula.docente(), "/cohorts/{id}/archive", Map.of(), aula.cohort()).expectStatus().isOk();
		aula.escuela().as(Role.ADMIN).put().uri("/api/v1/accounts/{id}/role", ex)
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("role", "STUDENT")).exchange()
				.expectStatus().isOk();
		TestUser cuenta = aula.escuela().user(Role.PROFESSOR);
		TestSession session = TestOrganization.sessionIn(aula.escuela().login(cuenta.email(), cuenta.password())
				.expectStatus().isOk().returnResult(Void.class));
		RestTestClient alumno = http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();

		get(alumno, LIST, aula.cohort()).expectStatus().isForbidden();
		get(alumno, ONE, seccion).expectStatus().isForbidden();
		noEscribe(alumno, aula.cohort(), seccion);
	}

	@Test
	void con_la_cohorte_archivada_se_lee_y_no_se_cambia_nada() {
		Aula aula = aula();
		UUID seccion = crear(aula, "Unidad 1");
		editar(aula.docente(), seccion, "Unidad 1", true, 0).expectStatus().isOk();
		RestTestClient alumno = inscripto(aula, "APPROVED");
		jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", aula.cohort());

		for (RestTestClient quien : List.of(alumno, aula.docente())) {
			assertThat(titulos(quien, aula.cohort())).containsExactly("Unidad 1");
			get(quien, ONE, seccion).expectStatus().isOk();
		}
		for (RestTestClient quien : List.of(aula.docente(), aula.escuela().as(Role.ADMIN))) {
			crearComo(quien, aula.cohort()).expectStatus().isEqualTo(409);
			editar(quien, seccion, "Otra", false, 1).expectStatus().isEqualTo(409);
			borrar(quien, seccion).expectStatus().isEqualTo(409);
		}
	}

	@Test
	void los_textos_se_miden_ya_normalizados_y_solo_aceptan_lo_permitido() {
		Aula aula = aula();
		String titulo = "한".repeat(200);
		String descripcion = "한".repeat(2000);
		// Descompuesto ocupa el triple y entra igual: se cuenta lo que se guarda.
		for (String form : List.of(titulo, Normalizer.normalize(titulo, Normalizer.Form.NFD))) {
			post(aula.docente(), LIST, Map.of("title", "  " + form + "\t", "description",
					Normalizer.normalize(descripcion, Normalizer.Form.NFD)), aula.cohort()).expectStatus().isCreated()
					.expectBody().jsonPath("$.title").isEqualTo(titulo).jsonPath("$.description")
					.isEqualTo(descripcion);
		}
		assertThat(jdbc.queryForList("SELECT char_length(title) || '/' || char_length(description) FROM courses_section"
				+ " WHERE cohort_id = ?", String.class, aula.cohort())).containsExactly("200/2000", "200/2000");
		post(aula.docente(), LIST, Map.of("title", "Con lineas", "description", "una\r\ndos 👩‍🏫"), aula.cohort())
				.expectStatus().isCreated().expectBody().jsonPath("$.description").isEqualTo("una\ndos 👩‍🏫");

		for (Map<String, String> malo : List.of(Map.of("title", titulo + "한"),
				Map.of("title", "Ok", "description", descripcion + "한"), Map.of("title", "   "),
				Map.of("title", "‍́"), Map.of("description", "sin título"), Map.of("title", "dos\nlíneas"),
				Map.of("title", "al ‮revés"), Map.of("title", "Ok", "description", "nulo \0"),
				Map.of("title", "x".repeat(200_000)))) {
			post(aula.docente(), LIST, malo, aula.cohort()).expectStatus().isBadRequest();
		}
		UUID seccion = crear(aula, "Unidad");
		editar(aula.docente(), seccion, titulo + "한", true, 0).expectStatus().isBadRequest();
		put(aula.docente(), seccion, Map.of("title", "Sin versión", "visible", true)).expectStatus().isBadRequest();
		put(aula.docente(), seccion, Map.of("title", "Sin visible", "version", 0)).expectStatus().isBadRequest();
		assertThat(titulos(aula.docente(), aula.cohort())).hasSize(4).contains("Unidad");
	}

	@Test
	void la_seccion_101_es_409_tambien_entre_dos_pedidos_a_la_vez() throws Exception {
		Aula aula = aula();
		jdbc.update("""
				INSERT INTO courses_section (id, version, organization_id, cohort_id, title, position, visible,
				    created_at, created_by, updated_at, updated_by)
				SELECT gen_random_uuid(), 0, organization_id, id, 'Unidad', n, false, now(), id, now(), id
				FROM courses_cohort, generate_series(1, 99) n WHERE id = ?""", aula.cohort());

		List<Integer> estados = mientrasSeTiene(aula.cohort(), "SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE",
				() -> estado(crearComo(aula.docente(), aula.cohort())),
				() -> estado(crearComo(aula.docente(), aula.cohort())));

		assertThat(estados).containsExactlyInAnyOrder(201, 409);
		assertThat(cuantas(aula.cohort())).isEqualTo(100);
		crearComo(aula.docente(), aula.cohort()).expectStatus().isEqualTo(409);
	}

	@Test
	void de_dos_que_editan_la_misma_version_el_segundo_recibe_409_y_no_pisa() throws Exception {
		Aula aula = aula();
		UUID seccion = crear(aula, "Unidad");
		editar(aula.docente(), seccion, "La primera", false, 0).expectStatus().isOk();
		editar(aula.docente(), seccion, "La segunda", false, 0).expectStatus().isEqualTo(409);
		assertThat(titulos(aula.docente(), aula.cohort())).containsExactly("La primera");

		List<Integer> estados = mientrasSeTiene(aula.cohort(), "SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE",
				() -> estado(editar(aula.docente(), seccion, "A la vez", false, 1)),
				() -> estado(editar(aula.docente(), seccion, "A la par", false, 1)));

		assertThat(estados).containsExactlyInAnyOrder(200, 409);
	}

	@Test
	void editar_mientras_se_borra_es_404_y_crear_mientras_se_archiva_es_409() throws Exception {
		Aula aula = aula();
		UUID seccion = crear(aula, "Unidad");

		assertThat(mientrasSeTiene(aula.cohort(), "SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE",
				() -> estado(borrar(aula.docente(), seccion)),
				() -> estado(editar(aula.docente(), seccion, "Tarde", true, 0)))).containsExactly(204, 404);
		assertThat(cuantas(aula.cohort())).isZero();

		assertThat(mientrasSeTiene(aula.cohort(),
				"UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?",
				() -> estado(crearComo(aula.docente(), aula.cohort())))).containsExactly(409);
		assertThat(cuantas(aula.cohort())).isZero();
	}

	/** Toma la cohorte, larga los pedidos de a uno hasta que todos la esperen, y la suelta. */
	@SafeVarargs
	private List<Integer> mientrasSeTiene(UUID cohort, String sql, java.util.concurrent.Callable<Integer>... pedidos)
			throws Exception {
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(pedidos.length + 1);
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
			List<Future<Integer>> responses = new java.util.ArrayList<>();
			for (var pedido : pedidos) {
				responses.add(threads.submit(pedido));
				awaitWaiting(responses.size());
			}
			release.countDown();
			holder.get(20, TimeUnit.SECONDS);
			List<Integer> statuses = new java.util.ArrayList<>();
			for (Future<Integer> response : responses) {
				statuses.add(response.get(20, TimeUnit.SECONDS));
			}
			return statuses;
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private void awaitWaiting(int requests) throws InterruptedException {
		for (int i = 0; i < 200 && waiting() < requests; i++) {
			Thread.sleep(25);
		}
		assertThat(waiting()).as("pedidos esperando la cohorte").isEqualTo(requests);
	}

	private int waiting() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%courses_cohort%'", Integer.class);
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

	/** Un alumno más de la cohorte, en ese estado. */
	private RestTestClient inscripto(Aula aula, String status) {
		RestTestClient alumno = cursos().cuenta(aula.escuela(), Role.STUDENT, "Alumna").client();
		inscribir(aula.docente(), aula.activa(), alumno, status);
		return alumno;
	}

	private static void inscribir(RestTestClient staff, Cursos.Activa cohort, RestTestClient alumno, String status) {
		String enrollment = (String) body(post(alumno, "/enrollments", Map.of("invitationCode", cohort.code(),
				"studentNumber", UUID.randomUUID().toString().substring(0, 8))).expectStatus().isCreated()).get("id");
		if (!status.equals("PENDING")) {
			post(staff, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		}
		if (status.equals("WITHDRAWN")) {
			post(staff, "/enrollments/{id}/withdraw", Map.of("reason", "se fue"), enrollment).expectStatus().isOk();
		}
	}

	private static UUID crear(Aula aula, String title) {
		return Cursos.id(post(aula.docente(), LIST, Map.of("title", title), aula.cohort()).expectStatus().isCreated());
	}

	private static RestTestClient.ResponseSpec crearComo(RestTestClient client, UUID cohort) {
		return post(client, LIST, Map.of("title", "Una más"), cohort);
	}

	private static RestTestClient.ResponseSpec put(RestTestClient client, UUID section, Map<String, Object> body) {
		return client.put().uri(Cursos.BASE + ONE, section).contentType(MediaType.APPLICATION_JSON).body(body)
				.exchange();
	}

	private static RestTestClient.ResponseSpec editar(RestTestClient client, UUID section, String title,
			boolean visible, int version) {
		return put(client, section, Map.of("title", title, "visible", visible, "version", version));
	}

	private static RestTestClient.ResponseSpec borrar(RestTestClient client, UUID section) {
		return client.delete().uri(Cursos.BASE + ONE, section).exchange();
	}

	private static void noEscribe(RestTestClient client, UUID cohort, UUID section) {
		Stream.of(crearComo(client, cohort), editar(client, section, "Intrusa", true, 0), borrar(client, section))
				.forEach(response -> response.expectStatus().isForbidden());
	}

	private static int estado(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	private static List<Object> titulos(RestTestClient client, UUID cohort) {
		return get(client, LIST, cohort).expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody().stream().map(s -> s.get("title")).toList();
	}

	private int cuantas(UUID cohort) {
		return jdbc.queryForObject("SELECT count(*) FROM courses_section WHERE cohort_id = ?", Integer.class, cohort);
	}
}
