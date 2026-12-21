package com.aulaquest.roadmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.roadmap.Camino.borrarNodo;
import static com.aulaquest.roadmap.Camino.borrarSeccion;
import static com.aulaquest.roadmap.Camino.conXp;
import static com.aulaquest.roadmap.Camino.crearNodo;
import static com.aulaquest.roadmap.Camino.crearSeccion;
import static com.aulaquest.roadmap.Camino.nodo;
import static com.aulaquest.roadmap.Camino.nodoDeDesafio;
import static com.aulaquest.roadmap.Camino.o;
import static com.aulaquest.roadmap.Camino.reemplazarNodo;
import static com.aulaquest.roadmap.Camino.reemplazarSeccion;
import static com.aulaquest.roadmap.Camino.seccion;
import static com.aulaquest.roadmap.Camino.seccionHoja;
import static com.aulaquest.roadmap.Camino.ver;
import static com.aulaquest.roadmap.Camino.y;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La estructura del camino por la API: criterios 1 a 5, 7 y 8. */
@IntegrationTest
class EstructuraRoadmapIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final JdbcTemplate jdbc;

	@Autowired
	EstructuraRoadmapIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.jdbc = jdbc;
	}

	/** Criterio 1. */
	@Test
	void el_docente_crea_la_primera_seccion_y_el_camino_la_muestra() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();

		assertThat(body(ver(curso.docente(), cohorte).expectStatus().isOk())).containsEntry("sections", List.of());
		Map<String, Object> creada = body(crearSeccion(curso.docente(), cohorte, Map.of("name", "  Unidad 1  "))
				.expectStatus().isCreated());

		assertThat(creada).containsEntry("name", "Unidad 1").containsEntry("position", 0).containsEntry("rule", null)
				.containsEntry("nodes", List.of());
		assertThat(secciones(curso.docente(), cohorte)).extracting(s -> s.get("name")).containsExactly("Unidad 1");
	}

	/** Criterio 1: dos primeras secciones a la vez dejan un solo camino con las dos. */
	@Test
	void dos_primeras_secciones_a_la_vez_dejan_un_solo_camino() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();

		CompletableFuture<Integer> una = CompletableFuture.supplyAsync(() -> crearSeccion(curso.docente(), cohorte,
				Map.of("name", "Unidad A")).expectBody().returnResult().getStatus().value());
		CompletableFuture<Integer> otra = CompletableFuture.supplyAsync(() -> crearSeccion(curso.docente(), cohorte,
				Map.of("name", "Unidad B")).expectBody().returnResult().getStatus().value());

		assertThat(List.of(una.join(), otra.join())).containsOnly(201);
		assertThat(jdbc.queryForObject("select count(*) from roadmap_roadmap where cohort_id = ?", Long.class, cohorte))
				.isEqualTo(1);
		assertThat(secciones(curso.docente(), cohorte)).extracting(s -> s.get("name"))
				.containsExactlyInAnyOrder("Unidad A", "Unidad B");
	}

	/** Criterio 2: cada tope en el borde, de los dos lados; con el malo nada cambia. */
	@Test
	void los_topes_se_cumplen_en_el_borde() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID unidad = seccion(docente, cohorte, "Unidad");
		String https2000 = "https://example.org/" + "a".repeat(2_000 - "https://example.org/".length());

		for (Map<String, Object> mala : List.<Map<String, Object>>of(Map.of("name", "ab"), Map.of("name", "한".repeat(81)),
				Map.of("name", "a".repeat(81)), Map.of("name", "   "), Map.of("position", 1_000), Map.of("position", -1))) {
			problema(crearSeccion(docente, cohorte, mala), 400, "validation-error");
		}
		for (Map<String, Object> malo : List.<Map<String, Object>>of(Map.of("title", "a"), Map.of("title", "한".repeat(81)),
				Map.of("description", "d".repeat(2_001)), Map.of("resourceUrl", https2000 + "a"),
				Map.of("resourceUrl", "javascript:alert(1)"), Map.of("resourceUrl", "data:text/html,hola"),
				Map.of("resourceUrl", "example.org/sin-esquema"), Map.of("resourceUrl", "//example.org"),
				Map.of("position", 2.5), Map.of("position", "3"))) {
			problema(crearNodo(docente, unidad, malo), 400, "validation-error");
		}
		assertThat(secciones(docente, cohorte)).hasSize(1).first().satisfies(s -> assertThat(s.get("nodes")).isEqualTo(List.of()));

		assertThat(body(crearSeccion(docente, cohorte, Map.of("name", "abc")).expectStatus().isCreated()))
				.containsEntry("name", "abc");
		assertThat(body(crearSeccion(docente, cohorte, Map.of("name", "한".repeat(80), "position", 999))
				.expectStatus().isCreated())).containsEntry("name", "한".repeat(80));
		assertThat(body(crearNodo(docente, unidad, Map.of("title", "ab")).expectStatus().isCreated())).containsEntry("title", "ab");
		assertThat(body(crearNodo(docente, unidad, Map.of("title", "한".repeat(80), "description", "한".repeat(2_000),
				"resourceUrl", https2000)).expectStatus().isCreated())).containsEntry("resourceUrl", https2000)
				.containsEntry("description", "한".repeat(2_000));
	}

	/** Criterio 2: la sección 51 y el nodo 501. */
	@Test
	void la_seccion_51_y_el_nodo_501_son_400() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID unidad = seccion(curso.docente(), cohorte, "Unidad");
		UUID camino = Camino.camino(jdbc, cohorte);
		Camino.seccionesEnLaBase(jdbc, escuela.id(), camino, 49);
		Camino.nodosEnLaBase(jdbc, escuela.id(), camino, unidad, 500);

		problema(crearSeccion(curso.docente(), cohorte, Map.of("name", "La 51")), 400, "validation-error");
		problema(crearNodo(curso.docente(), unidad, Map.of("title", "El 501")), 400, "validation-error");
		assertThat(jdbc.queryForObject("select count(*) from roadmap_section where roadmap_id = ?", Long.class, camino)).isEqualTo(50);
		assertThat(jdbc.queryForObject("select count(*) from roadmap_node where roadmap_id = ?", Long.class, camino)).isEqualTo(500);
	}

	/** Criterio 3. */
	@Test
	void el_desafio_es_de_la_cohorte_no_archivado_y_en_un_solo_nodo() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID unidad = seccion(docente, cohorte, "Unidad");
		UUID deOtraCohorte = Desafios.crear(docente, Desafios.cohorteActiva(docente).id(), Map.of());
		UUID archivado = Desafios.crear(docente, cohorte, Map.of());
		Desafios.archivar(docente, archivado).expectStatus().isOk();
		UUID desafio = Desafios.crear(docente, cohorte, Map.of());

		problema(crearNodo(docente, unidad, Map.of("type", "CHALLENGE", "challengeId", deOtraCohorte)), 400, "validation-error");
		problema(crearNodo(docente, unidad, Map.of("type", "CHALLENGE", "challengeId", UUID.randomUUID())), 400, "validation-error");
		problema(crearNodo(docente, unidad, Map.of("type", "CHALLENGE", "challengeId", archivado)), 400, "validation-error");
		problema(crearNodo(docente, unidad, Map.of("type", "CHALLENGE")), 400, "validation-error");
		problema(crearNodo(docente, unidad, Map.of("type", "CONTENT", "challengeId", desafio)), 400, "validation-error");
		problema(crearNodo(docente, unidad, Map.of("livesPolicy", "RECOVERY")), 400, "validation-error");

		UUID primero = nodoDeDesafio(docente, unidad, desafio);
		Desafios.problema(crearNodo(docente, unidad, Map.of("type", "CHALLENGE", "challengeId", desafio)), 409,
				"challenge-already-in-roadmap");
		assertThat(jdbc.queryForList("select id from roadmap_node where challenge_id = ?", UUID.class, desafio))
				.containsExactly(primero);
		Map<String, Object> visto = Desafios.body(ver(docente, cohorte).expectStatus().isOk());
		assertThat(visto.toString()).contains("challengeId=" + desafio).contains("status=DRAFT");
	}

	/** Criterio 3: el tipo y el desafío no cambian al reemplazar. */
	@Test
	void el_tipo_y_el_desafio_no_cambian_y_el_nodo_se_puede_mover() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID s1 = seccion(docente, cohorte, "Unidad 1");
		UUID s2 = seccion(docente, cohorte, "Unidad 2");
		UUID desafio = Desafios.crear(docente, cohorte, Map.of());
		UUID nodo = nodoDeDesafio(docente, s1, desafio);

		problema(reemplazarNodo(docente, nodo, Map.of("sectionId", s1, "type", "CONTENT")), 400, "validation-error");
		problema(reemplazarNodo(docente, nodo, Map.of("sectionId", s1, "challengeId", UUID.randomUUID())), 400, "validation-error");
		problema(reemplazarNodo(docente, nodo, Map.of("sectionId", UUID.randomUUID())), 400, "validation-error");

		Map<String, Object> movido = body(reemplazarNodo(docente, nodo, Map.of("sectionId", s2, "title", "Listas",
				"type", "CHALLENGE", "challengeId", desafio)).expectStatus().isOk());
		assertThat(movido).containsEntry("sectionId", s2.toString()).containsEntry("title", "Listas")
				.containsEntry("challengeId", desafio.toString()).containsEntry("type", "CHALLENGE");
	}

	/** Criterio 4: cada forma de regla mala es 400, y los bordes buenos pasan. */
	@Test
	void las_reglas_fuera_de_los_topes_o_mal_armadas_son_400() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID unidad = seccion(docente, cohorte, "Unidad");
		UUID camino = Camino.camino(jdbc, cohorte);
		List<UUID> desafios = Camino.nodosEnLaBase(jdbc, escuela.id(), camino, unidad, 51);
		UUID contenido = Desafios.id(crearNodo(docente, unidad, Map.of("title", "Lectura")).expectStatus().isCreated());
		UUID recuperacion = Desafios.id(crearNodo(docente, unidad, Map.of("type", "CHALLENGE", "livesPolicy", "RECOVERY",
				"challengeId", Desafios.crear(docente, cohorte, Map.of()))).expectStatus().isCreated());
		UUID otraCohorte = Desafios.cohorteActiva(docente).id();
		UUID seccionAjena = seccion(docente, otraCohorte, "Ajena");
		UUID destino = seccion(docente, cohorte, "Destino");
		UUID a = desafios.getFirst();

		List<Object> malas = new ArrayList<>(List.of(
				profundidad(6, nodo(a)), y(operandos(desafios, 21)), Map.of("op", "AND", "operands", List.of()),
				conXp(0), conXp(10_000_001), y(nodo(a), nodo(a)), y(nodo(contenido)), y(nodo(recuperacion)),
				y(seccionHoja(seccionAjena)), Map.of("op", "AND", "operands", List.of(nodo(a)), "extra", 1),
				Map.of("op", "AND", "operands", List.of(Map.of("node", a.toString(), "section", unidad.toString()))),
				Map.of("op", "XOR", "operands", List.of(nodo(a))), y(nodo(UUID.randomUUID()))));
		List<Object> grupos = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			grupos.add(o(operandos(desafios.subList(i * 17, Math.min(51, i * 17 + 17)), 17)));
		}
		malas.add(Map.of("op", "AND", "operands", grupos));
		for (Object mala : malas) {
			problema(reemplazarSeccion(docente, destino, Map.of("name", "Destino", "rule", mala)), 400, "validation-error");
		}
		assertThat(jdbc.queryForObject("select rule is null from roadmap_section where id = ?", Boolean.class, destino)).isTrue();

		List<Object> cincuenta = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			cincuenta.add(o(operandos(desafios.subList(i * 20, Math.min(50, i * 20 + 20)), Math.min(20, 50 - i * 20))));
		}
		for (Object buena : List.of(profundidad(5, nodo(a)), y(operandos(desafios, 20)), conXp(10_000_000),
				Map.of("op", "AND", "operands", cincuenta))) {
			reemplazarSeccion(docente, destino, Map.of("name", "Destino", "rule", buena)).expectStatus().isOk();
		}
		assertThat(body(reemplazarSeccion(docente, destino, Map.of("name", "Destino", "rule", conXp(10_000_000, nodo(a))))
				.expectStatus().isOk()).get("rule")).isEqualTo(Map.of("op", "AND", "minXp", 10_000_000,
						"operands", List.of(Map.of("node", a.toString()))));
	}

	/**
	 * Una clave repetida en la regla de un pedido es 400 y nada cambia (hallazgo 7 de la revisión,
	 * {@code regla-con-huecos}): antes se guardaba la última, y la primera no la veía la lista de lo permitido.
	 */
	@Test
	void una_clave_repetida_en_la_regla_es_400() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID unidad = seccion(docente, cohorte, "Unidad");
		UUID a = Camino.nodoDeDesafio(docente, unidad, Desafios.crear(docente, cohorte, Map.of()));
		UUID contenido = Desafios.id(crearNodo(docente, unidad, Map.of("title", "Lectura")).expectStatus().isCreated());
		UUID destino = seccion(docente, cohorte, "Destino");

		for (String regla : List.of(
				"{\"op\": \"XOR\", \"op\": \"AND\", \"operands\": [{\"node\": \"" + a + "\"}]}",
				"{\"op\": \"AND\", \"op\": \"OR\", \"operands\": [{\"node\": \"" + a + "\"}]}",
				"{\"op\": \"AND\", \"operands\": [{\"node\": \"" + contenido + "\", \"node\": \"" + a + "\"}]}")) {
			problema(Desafios.put(docente, Camino.BASE + "/sections/{id}", "{\"name\": \"Destino\", \"position\": 1, \"rule\": " + regla + "}",
					destino), 400, "validation-error");
		}
		assertThat(jdbc.queryForObject("select rule is null from roadmap_section where id = ?", Boolean.class, destino)).isTrue();
		// La misma regla sin la clave repetida pasa.
		Desafios.put(docente, Camino.BASE + "/sections/{id}", "{\"name\": \"Destino\", \"position\": 1, \"rule\": {\"op\": \"AND\","
				+ " \"operands\": [{\"node\": \"" + a + "\"}]}}", destino).expectStatus().isOk();
	}

	/** Criterio 5: cada ciclo es 409 y nada cambia. */
	@Test
	void una_regla_que_cierra_un_ciclo_es_409() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID s1 = seccion(docente, cohorte, "Unidad 1");
		UUID a = nodoDeDesafio(docente, s1, Desafios.crear(docente, cohorte, Map.of()));
		UUID b = nodoDeDesafio(docente, s1, Desafios.crear(docente, cohorte, Map.of()));

		reemplazarNodo(docente, a, Map.of("sectionId", s1, "rule", y(nodo(b)))).expectStatus().isOk();
		problema(reemplazarNodo(docente, b, Map.of("sectionId", s1, "rule", y(nodo(a)))), 409, "rule-cycle");
		problema(reemplazarNodo(docente, a, Map.of("sectionId", s1, "rule", y(seccionHoja(s1)))), 409, "rule-cycle");

		UUID s2 = Desafios.id(crearSeccion(docente, cohorte, Map.of("name", "Unidad 2", "rule", y(seccionHoja(s1))))
				.expectStatus().isCreated());
		problema(reemplazarNodo(docente, b, Map.of("sectionId", s1, "rule", y(seccionHoja(s2)))), 409, "rule-cycle");
		problema(crearNodo(docente, s1, Map.of("type", "CHALLENGE", "challengeId", Desafios.crear(docente, cohorte, Map.of()),
				"rule", y(seccionHoja(s2)))), 409, "rule-cycle");

		assertThat(jdbc.queryForObject("select rule::text from roadmap_node where id = ?", String.class, a)).contains(b.toString());
		assertThat(jdbc.queryForObject("select rule is null from roadmap_node where id = ?", Boolean.class, b)).isTrue();
		// Un nodo de contenido que pide completar su propia sección no es un ciclo: completarla no lo pide.
		crearNodo(docente, s1, Map.of("title", "Cierre", "rule", y(seccionHoja(s1)))).expectStatus().isCreated();
	}

	/** Criterio 7. */
	@Test
	void no_se_borra_lo_que_nombra_una_regla_ni_una_seccion_con_nodos() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID s1 = seccion(docente, cohorte, "Unidad 1");
		UUID a = nodoDeDesafio(docente, s1, Desafios.crear(docente, cohorte, Map.of()));
		UUID b = nodoDeDesafio(docente, s1, Desafios.crear(docente, cohorte, Map.of()));
		UUID s2 = Desafios.id(crearSeccion(docente, cohorte, Map.of("name", "Unidad 2", "rule", y(seccionHoja(s1), nodo(a))))
				.expectStatus().isCreated());

		borrarNodo(docente, a).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(Desafios.PROBLEM + "referenced-by-rule")
				.jsonPath("$.referencedBy[0].kind").isEqualTo("SECTION").jsonPath("$.referencedBy[0].id").isEqualTo(s2.toString());
		problema(borrarSeccion(docente, s1), 409, "referenced-by-rule");
		// Pasar a recuperación un nodo que nombra una regla dejaría una hoja que la regla no admite.
		problema(reemplazarNodo(docente, a, Map.of("sectionId", s1, "type", "CHALLENGE", "livesPolicy", "RECOVERY")), 409,
				"referenced-by-rule");

		reemplazarSeccion(docente, s2, Map.of("name", "Unidad 2")).expectStatus().isOk();
		problema(borrarSeccion(docente, s1), 409, "section-not-empty");
		borrarNodo(docente, a).expectStatus().isNoContent();
		borrarNodo(docente, b).expectStatus().isNoContent();
		borrarSeccion(docente, s1).expectStatus().isNoContent();
		borrarSeccion(docente, s2).expectStatus().isNoContent();
		assertThat(secciones(docente, cohorte)).isEmpty();
		problema(borrarNodo(docente, a), 404, "not-found");
	}

	/** Criterio 8. */
	@Test
	void solo_arma_el_camino_quien_tiene_papel_de_escritura_o_es_administrador_o_gestor() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta sinPapel = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		UUID unidad = seccion(curso.docente(), cohorte, "Unidad");
		UUID nodo = Desafios.id(crearNodo(curso.docente(), unidad, Map.of("title", "Lectura")).expectStatus().isCreated());

		for (RestTestClient sinPermiso : List.of(lector.client(), sinPapel.client(), curso.alumno())) {
			problema(crearSeccion(sinPermiso, cohorte, Map.of("name", "Otra")), 403, "forbidden");
			problema(reemplazarSeccion(sinPermiso, unidad, Map.of("name", "Otra")), 403, "forbidden");
			problema(borrarSeccion(sinPermiso, unidad), 403, "forbidden");
			problema(crearNodo(sinPermiso, unidad, Map.of()), 403, "forbidden");
			problema(reemplazarNodo(sinPermiso, nodo, Map.of("sectionId", unidad)), 403, "forbidden");
			problema(borrarNodo(sinPermiso, nodo), 403, "forbidden");
		}
		ver(lector.client(), cohorte).expectStatus().isOk();
		problema(ver(sinPapel.client(), cohorte), 403, "forbidden");
		problema(ver(curso.alumno(), cohorte), 403, "forbidden");
		assertThat(secciones(curso.docente(), cohorte)).hasSize(1);

		for (RestTestClient personal : List.of(escuela.as(Role.ADMIN), escuela.as(Role.GESTOR))) {
			UUID creada = seccion(personal, cohorte, "De la organización");
			reemplazarSeccion(personal, creada, Map.of("name", "Cambiada")).expectStatus().isOk();
			ver(personal, cohorte).expectStatus().isOk();
			borrarSeccion(personal, creada).expectStatus().isNoContent();
		}

		Desafios.archivarCohorte(curso.docente(), curso.cohorte(), curso.inscripcion()).expectStatus().isOk();
		problema(crearSeccion(curso.docente(), cohorte, Map.of("name", "Tarde")), 409, "conflict");
		problema(reemplazarSeccion(escuela.as(Role.ADMIN), unidad, Map.of("name", "Tarde")), 409, "conflict");
		problema(borrarNodo(curso.docente(), nodo), 409, "conflict");
		ver(curso.docente(), cohorte).expectStatus().isOk();
	}

	/** Los {@code CHECK} de la migración, aunque alguien escriba sin pasar por la entity (T2). */
	@Test
	void la_base_rechaza_lo_que_la_entity_no_deja() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID unidad = seccion(curso.docente(), curso.cohorte().id(), "Unidad");
		UUID camino = Camino.camino(jdbc, curso.cohorte().id());
		String insert = "insert into roadmap_node (id, organization_id, roadmap_id, section_id, type, title, challenge_id,"
				+ " lives_policy, position, created_at, updated_at) values (gen_random_uuid(), ?, ?, ?, ?, 'Nodo', ?, ?, 0, now(), now())";

		assertThatThrownBy(() -> jdbc.update(insert, escuela.id(), camino, unidad, "CONTENT", null, "RECOVERY"))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("roadmap_node_recovery_check");
		assertThatThrownBy(() -> jdbc.update(insert, escuela.id(), camino, unidad, "CONTENT", UUID.randomUUID(), "STANDARD"))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("roadmap_node_challenge_check");
		assertThatThrownBy(() -> jdbc.update(insert, escuela.id(), camino, unidad, "CHALLENGE", null, "STANDARD"))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("roadmap_node_challenge_check");
		UUID desafio = UUID.randomUUID();
		jdbc.update(insert, escuela.id(), camino, unidad, "CHALLENGE", desafio, "STANDARD");
		assertThatThrownBy(() -> jdbc.update(insert, escuela.id(), camino, unidad, "CHALLENGE", desafio, "STANDARD"))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("roadmap_node_challenge_key");
		UUID otroCamino = Camino.camino(jdbc, otraCohorteConCamino(curso));
		assertThatThrownBy(() -> jdbc.update(insert, escuela.id(), otroCamino, unidad, "CONTENT", null, "STANDARD"))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("roadmap_node_section_fkey");
	}

	private UUID otraCohorteConCamino(Desafios.Curso curso) {
		UUID otra = Desafios.cohorteActiva(curso.docente()).id();
		seccion(curso.docente(), otra, "Otra");
		return otra;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> secciones(RestTestClient client, UUID cohortId) {
		return (List<Map<String, Object>>) body(ver(client, cohortId).expectStatus().isOk()).get("sections");
	}

	private static Map<String, Object> profundidad(int niveles, Object hoja) {
		Map<String, Object> grupo = y(hoja);
		for (int i = 1; i < niveles; i++) {
			grupo = y(grupo);
		}
		return grupo;
	}

	private static Object[] operandos(List<UUID> nodos, int cantidad) {
		return nodos.subList(0, cantidad).stream().map(Camino::nodo).toArray();
	}
}
