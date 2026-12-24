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

/** El orden de las secciones y de los enlaces: entero o nada, con los permisos de escribir. */
@IntegrationTest
class OrdenarMaterialIT {

	private static final String LIST = "/cohorts/{id}/sections";
	private static final String SECTIONS = "/cohorts/{id}/sections/order";
	private static final String CONTENTS = "/sections/{id}/contents/order";
	private static final String TAKEN = "SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	OrdenarMaterialIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void el_orden_nuevo_se_guarda_y_solo_cambia_la_version_de_lo_que_se_movio() {
		Aula aula = aula();
		UUID a = seccion(aula, "A");
		UUID b = seccion(aula, "B");
		UUID c = seccion(aula, "C");

		ordenar(aula.docente(), SECTIONS, aula.cohort(), List.of(b, a, c)).expectStatus().isOk().expectBody()
				.jsonPath("$[*].title").isEqualTo(List.of("B", "A", "C")).jsonPath("$[*].version")
				.isEqualTo(List.of(1, 1, 0));
		assertThat(titulos(aula)).containsExactly("B", "A", "C");
		assertThat(seccion(aula, "D")).isNotNull();
		assertThat(titulos(aula)).containsExactly("B", "A", "C", "D");

		UUID uno = enlace(aula, a, "Uno");
		UUID dos = enlace(aula, a, "Dos");
		ordenar(aula.escuela().as(Role.ADMIN), CONTENTS, a, List.of(dos, uno)).expectStatus().isOk().expectBody()
				.jsonPath("$.contents[*].title").isEqualTo(List.of("Dos", "Uno")).jsonPath("$.contents[*].version")
				.isEqualTo(List.of(1, 1));
		assertThat(enlaces(aula, a)).containsExactly("Dos", "Uno");
	}

	@Test
	void una_lista_de_menos_de_mas_repetida_o_con_algo_ajeno_es_400_y_no_cambia_nada() {
		Aula aula = aula();
		UUID a = seccion(aula, "A");
		UUID b = seccion(aula, "B");
		UUID uno = enlace(aula, a, "Uno");
		UUID dos = enlace(aula, a, "Dos");
		UUID otroEnlace = enlace(aula, b, "Otro");
		Cursos.Activa otraCohorte = cursos().cohorteActiva(aula.escuela(), aula.docente());
		UUID ajena = Cursos.id(post(aula.docente(), LIST, Map.of("title", "Ajena"), otraCohorte.id()).expectStatus()
				.isCreated());

		for (List<UUID> mala : List.of(List.of(b), List.of(b, a, ajena), List.of(b, b), List.of(b, ajena),
				List.of(b, UUID.randomUUID()), List.<UUID>of())) {
			ordenar(aula.docente(), SECTIONS, aula.cohort(), mala).expectStatus().isBadRequest();
		}
		for (List<UUID> mala : List.of(List.of(dos), List.of(dos, uno, otroEnlace), List.of(dos, dos),
				List.of(dos, otroEnlace))) {
			ordenar(aula.docente(), CONTENTS, a, mala).expectStatus().isBadRequest();
		}
		for (Map<String, Object> cuerpo : List.<Map<String, Object>>of(Map.of(),
				Map.of("ids", java.util.Arrays.asList(b, null)), Map.of("ids", List.of("no", "es")))) {
			put(aula.docente(), SECTIONS, aula.cohort(), cuerpo).expectStatus().isBadRequest();
		}
		assertThat(titulos(aula)).containsExactly("A", "B");
		assertThat(enlaces(aula, a)).containsExactly("Uno", "Dos");
	}

	@Test
	void solo_ordena_quien_escribe_la_cohorte_y_archivada_no_se_ordena() {
		Aula aula = aula();
		UUID a = seccion(aula, "A");
		UUID b = seccion(aula, "B");
		UUID uno = enlace(aula, a, "Uno");
		UUID dos = enlace(aula, a, "Dos");
		Cursos.Cuenta lectura = cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Lectura");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", lectura.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();

		for (RestTestClient quien : List.of(lectura.client(), aula.escuela().as(Role.STUDENT),
				cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Sinpapel").client(),
				cursos().cuenta(aula.escuela(), Role.GESTOR, "Gestora").client())) {
			ordenar(quien, SECTIONS, aula.cohort(), List.of(b, a)).expectStatus().isForbidden();
			ordenar(quien, CONTENTS, a, List.of(dos, uno)).expectStatus().isForbidden();
		}
		RestTestClient ajeno = organizations.create().as(Role.ADMIN);
		ordenar(ajeno, SECTIONS, aula.cohort(), List.of(b, a)).expectStatus().isNotFound();
		ordenar(ajeno, CONTENTS, a, List.of(dos, uno)).expectStatus().isNotFound();

		jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", aula.cohort());
		ordenar(aula.docente(), SECTIONS, aula.cohort(), List.of(b, a)).expectStatus().isEqualTo(409);
		ordenar(aula.docente(), CONTENTS, a, List.of(dos, uno)).expectStatus().isEqualTo(409);
		assertThat(titulos(aula)).containsExactly("A", "B");
		assertThat(enlaces(aula, a)).containsExactly("Uno", "Dos");
	}

	@Test
	void ordenar_mientras_alguien_agrega_ve_lo_agregado_y_pide_volver_a_cargar() throws Exception {
		Aula aula = aula();
		UUID a = seccion(aula, "A");
		UUID b = seccion(aula, "B");
		UUID uno = enlace(aula, a, "Uno");
		UUID dos = enlace(aula, a, "Dos");

		assertThat(mientrasSeTiene(aula.cohort(), TAKEN,
				() -> estado(post(aula.docente(), LIST, Map.of("title", "C"), aula.cohort())),
				() -> estado(ordenar(aula.docente(), SECTIONS, aula.cohort(), List.of(b, a)))))
				.containsExactly(201, 400);
		assertThat(mientrasSeTiene(aula.cohort(), TAKEN,
				() -> estado(post(aula.docente(), "/sections/{id}/links",
						Map.of("title", "Tres", "url", "https://ejemplo.test"), a)),
				() -> estado(ordenar(aula.docente(), CONTENTS, a, List.of(dos, uno))))).containsExactly(201, 400);
		assertThat(titulos(aula)).containsExactly("A", "B", "C");
		assertThat(enlaces(aula, a)).containsExactly("Uno", "Dos", "Tres");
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

	private static UUID seccion(Aula aula, String title) {
		return Cursos.id(post(aula.docente(), LIST, Map.of("title", title), aula.cohort()).expectStatus()
				.isCreated());
	}

	private static UUID enlace(Aula aula, UUID section, String title) {
		return Cursos.id(post(aula.docente(), "/sections/{id}/links",
				Map.of("title", title, "url", "https://ejemplo.test"), section).expectStatus().isCreated());
	}

	private static RestTestClient.ResponseSpec put(RestTestClient client, String path, UUID id,
			Map<String, Object> body) {
		return client.put().uri(Cursos.BASE + path, id).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private static RestTestClient.ResponseSpec ordenar(RestTestClient client, String path, UUID id, List<UUID> ids) {
		return put(client, path, id, Map.of("ids", ids));
	}

	private static int estado(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	private static List<Object> titulos(Aula aula) {
		return get(aula.docente(), LIST, aula.cohort()).expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody().stream().map(s -> s.get("title")).toList();
	}

	@SuppressWarnings("unchecked")
	private static List<Object> enlaces(Aula aula, UUID section) {
		var contents = (List<Map<String, Object>>) body(get(aula.docente(), "/sections/{id}", section).expectStatus()
				.isOk()).get("contents");
		return contents.stream().map(c -> c.get("title")).toList();
	}
}
