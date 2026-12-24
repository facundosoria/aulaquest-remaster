package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.assertj.core.api.InstanceOfAssertFactories;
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

/** Los enlaces del material: viajan con su sección, con los mismos permisos, topes y carreras. */
@IntegrationTest
class ContenidosIT {

	private static final String LIST = "/cohorts/{id}/sections";
	private static final String SECTION = "/sections/{id}";
	private static final String LINKS = "/sections/{id}/links";
	private static final String ONE = "/contents/{id}";
	private static final String TAKEN = "SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	ContenidosIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void los_enlaces_aparecen_en_orden_con_su_seccion_cuando_se_la_hace_visible() {
		Aula aula = aula();
		RestTestClient alumno = inscripto(aula);
		UUID seccion = seccion(aula);
		UUID uno = enlace(aula.docente(), seccion, "Uno");
		UUID dos = enlace(aula.docente(), seccion, "Dos");

		assertThat(secciones(alumno, aula)).isEmpty();
		get(alumno, SECTION, seccion).expectStatus().isNotFound();
		visible(aula.docente(), seccion).expectStatus().isOk().expectBody().jsonPath("$.contents.length()")
				.isEqualTo(2);
		assertThat(titulos(alumno, seccion)).containsExactly("Uno", "Dos");
		assertThat(secciones(alumno, aula)).singleElement().satisfies(s -> assertThat(s.get("contents")).asList()
				.hasSize(2).first().asInstanceOf(InstanceOfAssertFactories.MAP).containsEntry("kind", "LINK")
				.containsEntry("url", "https://ejemplo.test/Uno").containsEntry("version", 0));

		borrar(aula.docente(), uno).expectStatus().isNoContent();
		enlace(aula.docente(), seccion, "Tres");
		assertThat(titulos(alumno, seccion)).containsExactly("Dos", "Tres");
		borrar(aula.docente(), uno).expectStatus().isNotFound();

		// Con la sección se van sus enlaces.
		aula.docente().delete().uri(Cursos.BASE + SECTION, seccion).exchange().expectStatus().isNoContent();
		editar(aula.docente(), dos, "Dos", 0).expectStatus().isNotFound();
		assertThat(cuantos(seccion)).isZero();
	}

	@Test
	void un_enlace_o_un_texto_que_no_se_acepta_es_400_y_los_largos_maximos_entran() {
		Aula aula = aula();
		UUID seccion = seccion(aula);
		String url = "https://ejemplo.test/" + "a".repeat(2_048 - 21);
		String titulo = "한".repeat(200);
		String descripcion = "한".repeat(2_000);
		UUID entra = Cursos.id(post(aula.docente(), LINKS,
				Map.of("title", titulo, "description", descripcion, "url", url), seccion).expectStatus().isCreated());
		assertThat(jdbc.queryForObject("SELECT char_length(title) || '/' || char_length(description) || '/'"
				+ " || char_length(url) FROM courses_content WHERE id = ?", String.class, entra))
				.isEqualTo("200/2000/2048");

		for (Map<String, String> malo : List.of(Map.of("title", "Ok", "url", url + "a"),
				Map.of("title", "Ok", "url", "javascript:alert(1)"),
				Map.of("title", "Ok", "url", "https://ana:clave@ejemplo.test"), Map.of("title", "Sin enlace"),
				Map.of("title", titulo + "한", "url", url),
				Map.of("title", "Ok", "description", descripcion + "한", "url", url),
				Map.of("url", "https://ejemplo.test"))) {
			post(aula.docente(), LINKS, malo, seccion).expectStatus().isBadRequest();
		}
		put(aula.docente(), entra, Map.of("title", "Ok", "url", "data:text/html,x", "version", 0)).expectStatus()
				.isBadRequest();
		put(aula.docente(), entra, Map.of("title", "Sin versión", "url", url)).expectStatus().isBadRequest();
		assertThat(titulos(aula.docente(), seccion)).containsExactly(titulo);
	}

	@Test
	void quien_no_escribe_la_cohorte_no_toca_sus_enlaces_ni_cuando_esta_archivada() {
		Aula aula = aula();
		UUID seccion = seccion(aula);
		UUID enlace = enlace(aula.docente(), seccion, "Uno");
		Cursos.Cuenta lectura = cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Lectura");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", lectura.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();

		for (RestTestClient quien : List.of(lectura.client(), inscripto(aula),
				cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Sinpapel").client(),
				cursos().cuenta(aula.escuela(), Role.GESTOR, "Gestora").client())) {
			crear(quien, seccion, "Intruso").expectStatus().isForbidden();
			editar(quien, enlace, "Intruso", 0).expectStatus().isForbidden();
			borrar(quien, enlace).expectStatus().isForbidden();
		}
		RestTestClient ajeno = organizations.create().as(Role.ADMIN);
		crear(ajeno, seccion, "Intruso").expectStatus().isNotFound();
		editar(ajeno, enlace, "Intruso", 0).expectStatus().isNotFound();
		borrar(ajeno, enlace).expectStatus().isNotFound();
		editar(aula.escuela().as(Role.ADMIN), enlace, "Uno", 0).expectStatus().isOk();

		jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", aula.cohort());
		crear(aula.docente(), seccion, "Tarde").expectStatus().isEqualTo(409);
		editar(aula.docente(), enlace, "Tarde", 1).expectStatus().isEqualTo(409);
		borrar(aula.docente(), enlace).expectStatus().isEqualTo(409);
		assertThat(titulos(aula.docente(), seccion)).containsExactly("Uno");
	}

	@Test
	void el_contenido_101_es_409_tambien_entre_dos_pedidos_a_la_vez() throws Exception {
		Aula aula = aula();
		UUID seccion = seccion(aula);
		jdbc.update("""
				INSERT INTO courses_content (id, version, organization_id, cohort_id, section_id, kind, title, position,
				    url, created_at, created_by, updated_at, updated_by)
				SELECT gen_random_uuid(), 0, organization_id, cohort_id, id, 'LINK', 'Enlace', n,
				    'https://ejemplo.test', now(), id, now(), id
				FROM courses_section, generate_series(1, 99) n WHERE id = ?""", seccion);

		assertThat(mientrasSeTiene(aula.cohort(), TAKEN, () -> estado(crear(aula.docente(), seccion, "A")),
				() -> estado(crear(aula.docente(), seccion, "B")))).containsExactlyInAnyOrder(201, 409);
		assertThat(cuantos(seccion)).isEqualTo(100);
		// El tope es por sección.
		enlace(aula.docente(), seccion(aula), "Otra");
	}

	@Test
	void el_segundo_que_edita_recibe_409_y_agregar_a_una_seccion_que_se_borra_es_404() throws Exception {
		Aula aula = aula();
		UUID seccion = seccion(aula);
		UUID enlace = enlace(aula.docente(), seccion, "Uno");
		editar(aula.docente(), enlace, "La primera", 0).expectStatus().isOk().expectBody().jsonPath("$.version")
				.isEqualTo(1);
		editar(aula.docente(), enlace, "La segunda", 0).expectStatus().isEqualTo(409);
		assertThat(titulos(aula.docente(), seccion)).containsExactly("La primera");

		assertThat(mientrasSeTiene(aula.cohort(), TAKEN,
				() -> estado(editar(aula.docente(), enlace, "A la vez", 1)),
				() -> estado(editar(aula.docente(), enlace, "A la par", 1)))).containsExactlyInAnyOrder(200, 409);

		assertThat(mientrasSeTiene(aula.cohort(), TAKEN,
				() -> estado(aula.docente().delete().uri(Cursos.BASE + SECTION, seccion).exchange()),
				() -> estado(crear(aula.docente(), seccion, "Tarde")))).containsExactly(204, 404);
		assertThat(cuantos(seccion)).isZero();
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

	private RestTestClient inscripto(Aula aula) {
		RestTestClient alumno = cursos().cuenta(aula.escuela(), Role.STUDENT, "Alumna").client();
		String enrollment = (String) body(post(alumno, "/enrollments", Map.of("invitationCode", aula.activa().code(),
				"studentNumber", UUID.randomUUID().toString().substring(0, 8))).expectStatus().isCreated()).get("id");
		post(aula.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return alumno;
	}

	private static UUID seccion(Aula aula) {
		return Cursos.id(post(aula.docente(), LIST, Map.of("title", "Unidad"), aula.cohort()).expectStatus()
				.isCreated());
	}

	private static RestTestClient.ResponseSpec crear(RestTestClient client, UUID section, String title) {
		return post(client, LINKS, Map.of("title", title, "url", "https://ejemplo.test/" + title), section);
	}

	private static UUID enlace(RestTestClient client, UUID section, String title) {
		return Cursos.id(crear(client, section, title).expectStatus().isCreated());
	}

	private static RestTestClient.ResponseSpec put(RestTestClient client, UUID content, Map<String, Object> body) {
		return client.put().uri(Cursos.BASE + ONE, content).contentType(MediaType.APPLICATION_JSON).body(body)
				.exchange();
	}

	private static RestTestClient.ResponseSpec editar(RestTestClient client, UUID content, String title, int version) {
		return put(client, content, Map.of("title", title, "url", "https://ejemplo.test/x", "version", version));
	}

	private static RestTestClient.ResponseSpec borrar(RestTestClient client, UUID content) {
		return client.delete().uri(Cursos.BASE + ONE, content).exchange();
	}

	private static RestTestClient.ResponseSpec visible(RestTestClient client, UUID section) {
		return client.put().uri(Cursos.BASE + SECTION, section).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("title", "Unidad", "visible", true, "version", 0)).exchange();
	}

	private static int estado(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	private static List<Map<String, Object>> secciones(RestTestClient client, Aula aula) {
		return get(client, LIST, aula.cohort()).expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody();
	}

	@SuppressWarnings("unchecked")
	private static List<Object> titulos(RestTestClient client, UUID section) {
		var contents = (List<Map<String, Object>>) body(get(client, SECTION, section).expectStatus().isOk())
				.get("contents");
		return contents.stream().map(c -> c.get("title")).toList();
	}

	private int cuantos(UUID section) {
		return jdbc.queryForObject("SELECT count(*) FROM courses_content WHERE section_id = ?", Integer.class, section);
	}
}
