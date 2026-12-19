package com.aulaquest.theoretical;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.componer;
import static com.aulaquest.theoretical.Teorico.composicion;
import static com.aulaquest.theoretical.Teorico.elementos;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.porEnunciado;
import static com.aulaquest.theoretical.Teorico.pregunta;
import static com.aulaquest.theoretical.Teorico.preguntas;
import static org.assertj.core.api.Assertions.assertThat;

/** Lo que ve el alumno de su intento abierto: nunca la clave (criterios 9 a 12). */
@IntegrationTest
class PreguntasDelIntentoIT {

	/** Valores de clave inventados para buscarlos en el cuerpo crudo. */
	private static final List<String> CLAVES = List.of("respuesta-secreta-7f3", "otra-aceptada-9q2", "2.718281",
			"0.000271", "61.25", "38.75", "answerKey", "\"correct\"", "\"weights\"", "\"accepted\"", "typoTolerance",
			"\"tolerance\"", "\"pairs\"", "\"order\"", "\"floor\"", "\"value\"", "earned");

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final JdbcTemplate jdbc;

	@Autowired
	PreguntasDelIntentoIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.jdbc = jdbc;
	}

	/** Criterio 9: cada payload con los campos públicos de su tipo, no-store, y ningún valor de clave en el cuerpo. */
	@Test
	void el_alumno_ve_sus_preguntas_sin_ningun_valor_de_la_clave() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Teorico.publicado(curso, Map.of(),
				entrada(cargar(curso.docente(), cohorte, pregunta("MULTIPLE_CHOICE", "Opción múltiple",
						Map.of("options", elementos("a", "Rojo", "b", "Verde", "c", "Azul"), "multiple", true),
						Map.of("mode", "WEIGHTED", "weights", Map.of("a", 61.25, "b", 38.75, "c", -100), "floor", -100))), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("Verdadero o falso", true, -100)), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.respuestaCorta("Respuesta corta", "respuesta-secreta-7f3",
						"otra-aceptada-9q2")), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.numerica("Numérica", 2.718281, 0.000271)), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.emparejar("Emparejar")), 10),
				entrada(cargar(curso.docente(), cohorte, Teorico.ordenar("Ordenar")), 10));
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		RestTestClient.ResponseSpec respuesta = preguntas(curso.alumno(), intento).expectStatus().isOk()
				.expectHeader().valueEquals("Cache-Control", "no-store");
		String crudo = Teorico.crudo(respuesta);

		assertThat(CLAVES).allSatisfy(valor -> assertThat(crudo).doesNotContain(valor));
		List<Map<String, Object>> vistas = list(preguntas(curso.alumno(), intento));
		assertThat(vistas).hasSize(6).allSatisfy(p -> assertThat(p.keySet())
				.containsExactlyInAnyOrder("position", "type", "statement", "points", "payload", "answer"));
		assertThat(campos(porEnunciado(vistas, "Opción múltiple"))).containsExactlyInAnyOrder("options", "multiple");
		assertThat(campos(porEnunciado(vistas, "Verdadero o falso"))).isEmpty();
		assertThat(campos(porEnunciado(vistas, "Respuesta corta"))).isEmpty();
		assertThat(campos(porEnunciado(vistas, "Numérica"))).containsExactly("unit");
		assertThat(campos(porEnunciado(vistas, "Emparejar"))).containsExactlyInAnyOrder("left", "right");
		assertThat(campos(porEnunciado(vistas, "Ordenar"))).containsExactly("items");
		assertThat(elementosDe(porEnunciado(vistas, "Opción múltiple"), "options"))
				.allSatisfy(o -> assertThat(o.keySet()).containsExactlyInAnyOrder("id", "text"));
		assertThat(porEnunciado(vistas, "Emparejar").get("points")).isEqualTo(10.0);
	}

	/** Criterio 10: ordenar nunca sale en el orden correcto; emparejar sale en el orden guardado, el mismo cada vez. */
	@Test
	void ordenar_no_sale_en_orden_y_emparejar_sale_en_el_orden_guardado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Teorico.publicado(curso, Map.of("retries", 3),
				entrada(cargar(curso.docente(), cohorte, Teorico.emparejar("Emparejar")), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.ordenar("Ordenar")), 50));

		for (int vez = 0; vez < 4; vez++) {
			UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
			List<Map<String, Object>> vistas = list(preguntas(curso.alumno(), intento).expectStatus().isOk());
			assertThat(ids(porEnunciado(vistas, "Ordenar"), "items")).containsExactlyInAnyOrder("e1", "e2", "e3", "e4")
					.isNotEqualTo(List.of("e1", "e2", "e3", "e4"));
			Map<String, Object> emparejar = porEnunciado(vistas, "Emparejar");
			assertThat(ids(emparejar, "right")).isEqualTo(guardado(intento, (Integer) emparejar.get("position")));
			assertThat(ids(emparejar, "left")).containsExactly("l1", "l2", "l3", "l4");
			assertThat(list(preguntas(curso.alumno(), intento))).isEqualTo(vistas);
			entregar(curso.alumno(), intento).expectStatus().isOk();
		}
	}

	/** Criterio 11: un grupo que sortea 2 de 4 más 2 fijas: 4 distintas que suman 100, siempre las mismas. */
	@Test
	void cada_intento_sortea_del_grupo_y_guarda_lo_sorteado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Desafios.crear(curso.docente(), cohorte, Map.of("retries", 3));
		Set<String> grupo = Set.of("G1", "G2", "G3", "G4");
		componer(curso.docente(), desafio, composicion(List.of(
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("F1", true, 0)), 25),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("G1", true, 0)), 25, "g"),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("G2", true, 0)), 25, "g"),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("G3", true, 0)), 25, "g"),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("G4", true, 0)), 25, "g"),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("F2", true, 0)), 25)),
				List.of(Map.of("key", "g", "drawCount", 2)))).expectStatus().isOk();
		Desafios.publicar(curso.docente(), desafio).expectStatus().isOk();

		Set<Set<String>> sorteos = new HashSet<>();
		for (int vez = 0; vez < 4; vez++) {
			UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
			List<Map<String, Object>> vistas = list(preguntas(curso.alumno(), intento).expectStatus().isOk());
			List<String> enunciados = vistas.stream().map(p -> (String) p.get("statement")).toList();
			assertThat(enunciados).hasSize(4).doesNotHaveDuplicates().contains("F1", "F2");
			Set<String> sorteadas = new HashSet<>(enunciados);
			sorteadas.removeAll(Set.of("F1", "F2"));
			assertThat(grupo).containsAll(sorteadas);
			sorteos.add(sorteadas);
			assertThat(vistas.stream().map(p -> new BigDecimal(p.get("points").toString())).reduce(BigDecimal.ZERO,
					BigDecimal::add)).isEqualByComparingTo("100");
			assertThat(vistas).extracting(p -> p.get("position")).containsExactly(1, 2, 3, 4);
			assertThat(list(preguntas(curso.alumno(), intento))).isEqualTo(vistas);
			entregar(curso.alumno(), intento).expectStatus().isOk();
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_attempt_question q JOIN challenges_attempt a"
				+ " ON a.id = q.attempt_id WHERE a.challenge_id = ?", Integer.class, desafio)).isEqualTo(16);
	}

	/** Criterio 12: el intento de otro alumno no existe para él. */
	@Test
	void el_intento_de_otro_alumno_da_404() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = Teorico.publicado(curso, Map.of(),
				entrada(cargar(curso.docente(), curso.cohorte().id(), Teorico.verdaderoFalso("Única", true, 0)), 100));
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Desafios.Cuenta otro = desafios.cuenta(escuela, Role.STUDENT, "Otro");
		Desafios.validado(curso.docente(), otro.client(), curso.cohorte(), "O-1");

		problema(preguntas(otro.client(), intento), 404, "not-found");
		problema(Teorico.responder(otro.client(), intento, 1, Map.of("value", true)), 404, "not-found");
		problema(Teorico.revision(otro.client(), intento), 404, "not-found");
		entregar(curso.alumno(), intento).expectStatus().isOk();
		problema(Teorico.revision(otro.client(), intento), 404, "not-found");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_answer WHERE attempt_id = ?", Integer.class,
				intento)).isZero();
	}

	@SuppressWarnings("unchecked")
	private static Set<String> campos(Map<String, Object> pregunta) {
		return ((Map<String, Object>) pregunta.get("payload")).keySet();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> elementosDe(Map<String, Object> pregunta, String campo) {
		return (List<Map<String, Object>>) ((Map<String, Object>) pregunta.get("payload")).get(campo);
	}

	private static List<String> ids(Map<String, Object> pregunta, String campo) {
		return elementosDe(pregunta, campo).stream().map(e -> (String) e.get("id")).toList();
	}

	private List<String> guardado(UUID intento, int posicion) {
		return jdbc.queryForList("SELECT t.e FROM theoretical_attempt_question q,"
				+ " jsonb_array_elements_text(q.display_order) WITH ORDINALITY AS t(e, n)"
				+ " WHERE q.attempt_id = ? AND q.position = ? ORDER BY t.n", String.class, intento, posicion);
	}
}
