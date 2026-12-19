package com.aulaquest.theoretical;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.items;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.put;
import static com.aulaquest.theoretical.Teorico.BASE;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.cargarPedido;
import static com.aulaquest.theoretical.Teorico.elementos;
import static com.aulaquest.theoretical.Teorico.pregunta;
import static org.assertj.core.api.Assertions.assertThat;

/** El banco de preguntas de una cohorte (criterios 1 a 4). */
@IntegrationTest
class BancoIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final JdbcTemplate jdbc;

	@Autowired
	BancoIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.jdbc = jdbc;
	}

	/** Criterio 1: los seis tipos dan la versión 1; editar da la 2 y la 1 no cambia. */
	@Test
	void cargar_una_pregunta_de_cada_tipo_da_la_version_1_y_editarla_la_2() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		for (Map<String, Object> una : List.of(Teorico.opcionMultiple("¿Color de la hoja?"),
				Teorico.verdaderoFalso("¿El sol es una estrella?", true, 0), Teorico.respuestaCorta("¿Hortaliza naranja?",
						"zanahoria"), Teorico.numerica("¿Pi?", 3.14, 0.01), Teorico.emparejar("Números"),
				Teorico.ordenar("Ordinales"))) {
			Map<String, Object> creada = body(cargarPedido(docente, cohorte, una).expectStatus().isCreated());
			assertThat(creada).containsEntry("versionNumber", 1).containsEntry("type", una.get("type"))
					.containsEntry("cohortId", cohorte.toString());
			assertThat(creada.get("answerKey")).isEqualTo(una.get("answerKey"));
		}
		UUID id = cargar(docente, cohorte, Teorico.verdaderoFalso("Versión uno", true, 0));

		Map<String, Object> editada = body(put(docente, BASE + "/questions/{id}",
				Teorico.verdaderoFalso("Versión dos", false, -100), id).expectStatus().isOk());

		assertThat(editada).containsEntry("versionNumber", 2).containsEntry("statement", "Versión dos");
		assertThat(jdbc.queryForList("SELECT number, statement, answer_key::text AS clave FROM theoretical_question_version"
				+ " WHERE question_id = ? ORDER BY number", id))
				.extracting(v -> v.get("number"), v -> v.get("statement"))
				.containsExactly(org.assertj.core.groups.Tuple.tuple(1, "Versión uno"),
						org.assertj.core.groups.Tuple.tuple(2, "Versión dos"));
		assertThat(body(get(docente, BASE + "/questions/{id}", id).expectStatus().isOk()))
				.containsEntry("versionNumber", 2);
		// El tipo no cambia entre versiones.
		problema(put(docente, BASE + "/questions/{id}", Teorico.numerica("Otra", 1, 0), id), 400, "validation-error");
		assertThat(items(get(docente, BASE + "/cohorts/{id}/questions", cohorte).expectStatus().isOk())).hasSize(7);
	}

	/** Criterio 2: cada límite en el borde, por la API. */
	@Test
	void cada_limite_rechaza_por_uno_y_pasa_en_el_borde() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();

		List<Map<String, Object>> rechazadas = new ArrayList<>();
		rechazadas.add(conEnunciado(Teorico.verdaderoFalso("x", true, 0), "a".repeat(10_001)));
		rechazadas.add(opciones(1, "x", "o1"));
		rechazadas.add(opciones(21, "x", "o1"));
		rechazadas.add(opciones(2, "x".repeat(1_001), "o1"));
		rechazadas.add(ordenar("ñ", "b"));
		rechazadas.add(ordenar("a".repeat(41), "b"));
		rechazadas.add(ordenar("a", "a"));
		rechazadas.add(pesos(Map.of("o1", 50, "o2", 49.9)));
		rechazadas.add(pesos(Map.of("o1", 100, "o2", -100.5)));
		rechazadas.add(Teorico.verdaderoFalso("x", true, -50));
		rechazadas.add(Teorico.respuestaCorta("x", IntStream.rangeClosed(1, 21).mapToObj(i -> "r" + i)
				.toArray(String[]::new)));
		rechazadas.add(Teorico.numerica("x", 3.14, -0.01));
		rechazadas.add(pregunta("MULTIPLE_CHOICE", "x",
				Map.of("options", elementos("a", "x", "b", "y"), "multiple", false, "correct", "a"),
				Map.of("mode", "SINGLE", "correct", "a")));
		for (Map<String, Object> una : rechazadas) {
			problema(cargarPedido(docente, cohorte, una), 400, "validation-error");
		}

		List<Map<String, Object>> aceptadas = new ArrayList<>();
		aceptadas.add(conEnunciado(Teorico.verdaderoFalso("x", true, 0), "a".repeat(10_000)));
		aceptadas.add(conEnunciado(Teorico.verdaderoFalso("x", true, 0), "한".repeat(10_000)));
		aceptadas.add(opciones(2, "x", "o1"));
		aceptadas.add(opciones(20, "x", "o20"));
		aceptadas.add(opciones(2, "x".repeat(1_000), "o1"));
		aceptadas.add(opciones(2, "한".repeat(1_000), "o1"));
		aceptadas.add(ordenar("a".repeat(40), "b"));
		aceptadas.add(pesos(Map.of("o1", 50, "o2", 49.95)));
		for (Map<String, Object> una : aceptadas) {
			cargarPedido(docente, cohorte, una).expectStatus().isCreated();
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_question WHERE cohort_id = ?", Integer.class,
				cohorte)).isEqualTo(aceptadas.size());
	}

	/** Criterio 3: quién ve el banco y quién lo carga. */
	@Test
	void solo_lectura_ve_y_no_carga_y_sin_papel_el_admin_o_el_alumno_no_hacen_nada() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID pregunta = cargar(curso.docente(), cohorte, Teorico.opcionMultiple("¿Color?"));
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");

		problema(cargarPedido(lector.client(), cohorte, Teorico.opcionMultiple("Otra")), 403, "forbidden");
		problema(put(lector.client(), BASE + "/questions/{id}", Teorico.opcionMultiple("Otra"), pregunta), 403, "forbidden");
		assertThat(items(get(lector.client(), BASE + "/cohorts/{id}/questions", cohorte).expectStatus().isOk()))
				.singleElement().satisfies(q -> assertThat(q.get("answerKey")).isNotNull());
		get(lector.client(), BASE + "/questions/{id}", pregunta).expectStatus().isOk();

		Desafios.Cuenta sinPapel = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		for (RestTestClient quien : List.of(sinPapel.client(), escuela.as(Role.ADMIN), curso.alumno())) {
			problema(cargarPedido(quien, cohorte, Teorico.opcionMultiple("Otra")), 403, "forbidden");
			problema(get(quien, BASE + "/cohorts/{id}/questions", cohorte), 403, "forbidden");
			problema(get(quien, BASE + "/questions/{id}", pregunta), 403, "forbidden");
		}
		curso.docente().delete().uri(BASE + "/questions/{id}", pregunta).exchange().expectStatus().isNoContent();
	}

	/** Criterio 4: lo borrado no está en el banco y la composición que lo usa no cambia; archivada, 409. */
	@Test
	void una_pregunta_borrada_no_se_ve_y_la_composicion_sigue_y_en_una_cohorte_archivada_no_se_toca() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID borrada = cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("La que se borra", true, 0));
		UUID queda = cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("La que queda", true, 0));
		UUID desafio = Desafios.crear(curso.docente(), cohorte, Map.of());
		Teorico.componerCon(curso.docente(), desafio, Teorico.entrada(borrada, 50), Teorico.entrada(queda, 50))
				.expectStatus().isOk();

		curso.docente().delete().uri(BASE + "/questions/{id}", borrada).exchange().expectStatus().isNoContent();

		assertThat(items(get(curso.docente(), BASE + "/cohorts/{id}/questions", cohorte)))
				.extracting(q -> q.get("statement")).containsExactly("La que queda");
		problema(get(curso.docente(), BASE + "/questions/{id}", borrada), 404, "not-found");
		problema(put(curso.docente(), BASE + "/questions/{id}", Teorico.verdaderoFalso("x", true, 0), borrada), 404,
				"not-found");
		assertThat(entradas(curso.docente(), desafio)).extracting(e -> e.get("statement"))
				.containsExactly("La que se borra", "La que queda");
		Desafios.publicar(curso.docente(), desafio).expectStatus().isOk();

		Desafios.archivarCohorte(curso.docente(), curso.cohorte(), curso.inscripcion()).expectStatus().isOk();
		problema(Teorico.cargarPedido(curso.docente(), cohorte, Teorico.verdaderoFalso("x", true, 0)), 409, "conflict");
		problema(put(curso.docente(), BASE + "/questions/{id}", Teorico.verdaderoFalso("x", true, 0), queda), 409,
				"conflict");
		problema(curso.docente().delete().uri(BASE + "/questions/{id}", queda).exchange(), 409, "conflict");
		get(curso.docente(), BASE + "/cohorts/{id}/questions", cohorte).expectStatus().isOk();
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> entradas(RestTestClient quien, UUID desafio) {
		return (List<Map<String, Object>>) body(get(quien, BASE + "/challenges/{id}/composition", desafio)
				.expectStatus().isOk()).get("entries");
	}

	private static Map<String, Object> conEnunciado(Map<String, Object> pregunta, String enunciado) {
		Map<String, Object> copia = new HashMap<>(pregunta);
		copia.put("statement", enunciado);
		return copia;
	}

	private static Map<String, Object> opciones(int cuantas, String texto, String correcta) {
		List<Map<String, Object>> lista = IntStream.rangeClosed(1, cuantas)
				.mapToObj(i -> Map.<String, Object>of("id", "o" + i, "text", texto)).toList();
		return pregunta("MULTIPLE_CHOICE", "¿Cuál?", Map.of("options", lista, "multiple", false),
				Map.of("mode", "SINGLE", "correct", correcta));
	}

	private static Map<String, Object> ordenar(String uno, String otro) {
		return pregunta("ORDERING", "Ordená", Map.of("items", elementos(uno, "x", otro, "y")),
				Map.of("order", List.of(uno, otro)));
	}

	private static Map<String, Object> pesos(Map<String, Object> pesos) {
		return pregunta("MULTIPLE_CHOICE", "¿Cuáles?", Map.of("options", elementos("o1", "x", "o2", "y"), "multiple", true),
				Map.of("mode", "WEIGHTED", "weights", pesos));
	}
}
