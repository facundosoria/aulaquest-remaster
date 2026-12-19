package com.aulaquest.theoretical;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.post;
import static com.aulaquest.challenges.Desafios.put;

/**
 * Lo que repiten los tests de integración de {@code theoretical}: preguntas de cada tipo, la composición y lo
 * que el alumno pide de su intento. La cohorte, el desafío y el intento salen por las APIs de {@code courses} y
 * {@code challenges} ({@link Desafios}); el contenido es el real, sin programar.
 */
final class Teorico {

	static final String BASE = "/api/v1/theoretical";

	private Teorico() {
	}

	// --- Preguntas: el payload y la clave de cada tipo, con valores de clave fáciles de buscar.

	static Map<String, Object> pregunta(String tipo, String enunciado, Object payload, Object clave) {
		Map<String, Object> pregunta = new LinkedHashMap<>();
		pregunta.put("type", tipo);
		pregunta.put("statement", enunciado);
		pregunta.put("payload", payload);
		pregunta.put("answerKey", clave);
		return pregunta;
	}

	static List<Map<String, Object>> elementos(String... idTexto) {
		List<Map<String, Object>> lista = new java.util.ArrayList<>();
		for (int i = 0; i < idTexto.length; i += 2) {
			lista.add(Map.of("id", idTexto[i], "text", idTexto[i + 1]));
		}
		return lista;
	}

	/** Opción múltiple de una correcta ({@code b}) entre {@code a}, {@code b} y {@code c}. */
	static Map<String, Object> opcionMultiple(String enunciado) {
		return pregunta("MULTIPLE_CHOICE", enunciado,
				Map.of("options", elementos("a", "Rojo", "b", "Verde", "c", "Azul"), "multiple", false),
				Map.of("mode", "SINGLE", "correct", "b"));
	}

	static Map<String, Object> verdaderoFalso(String enunciado, boolean valor, int piso) {
		return pregunta("TRUE_FALSE", enunciado, Map.of(), Map.of("value", valor, "floor", piso));
	}

	static Map<String, Object> respuestaCorta(String enunciado, String... aceptadas) {
		return pregunta("SHORT_ANSWER", enunciado, Map.of(), Map.of("accepted", List.of(aceptadas), "typoTolerance", false));
	}

	static Map<String, Object> numerica(String enunciado, double valor, double tolerancia) {
		return pregunta("NUMERIC", enunciado, Map.of("unit", "cm"), Map.of("value", valor, "tolerance", tolerancia));
	}

	/** Cuatro pares: {@code l1-r1} ... {@code l4-r4}. */
	static Map<String, Object> emparejar(String enunciado) {
		return pregunta("MATCHING", enunciado,
				Map.of("left", elementos("l1", "Uno", "l2", "Dos", "l3", "Tres", "l4", "Cuatro"),
						"right", elementos("r1", "One", "r2", "Two", "r3", "Three", "r4", "Four")),
				Map.of("pairs", Map.of("l1", "r1", "l2", "r2", "l3", "r3", "l4", "r4")));
	}

	/** Cuatro elementos; el orden correcto es {@code e1, e2, e3, e4}. */
	static Map<String, Object> ordenar(String enunciado) {
		return pregunta("ORDERING", enunciado,
				Map.of("items", elementos("e1", "Primero", "e2", "Segundo", "e3", "Tercero", "e4", "Cuarto")),
				Map.of("order", List.of("e1", "e2", "e3", "e4")));
	}

	static RestTestClient.ResponseSpec cargarPedido(RestTestClient docente, UUID cohortId, Map<String, Object> pregunta) {
		return post(docente, BASE + "/cohorts/{id}/questions", pregunta, cohortId);
	}

	static UUID cargar(RestTestClient docente, UUID cohortId, Map<String, Object> pregunta) {
		return id(cargarPedido(docente, cohortId, pregunta).expectStatus().isCreated());
	}

	// --- Composición.

	static Map<String, Object> entrada(UUID pregunta, Object puntos) {
		return entrada(pregunta, puntos, null);
	}

	static Map<String, Object> entrada(UUID pregunta, Object puntos, String grupo) {
		Map<String, Object> entrada = new HashMap<>();
		entrada.put("questionId", pregunta);
		entrada.put("points", puntos);
		entrada.put("pool", grupo);
		return entrada;
	}

	static Map<String, Object> composicion(List<Map<String, Object>> entradas, List<Map<String, Object>> grupos) {
		return Map.of("shuffleQuestions", false, "entries", entradas, "pools", grupos);
	}

	static RestTestClient.ResponseSpec componer(RestTestClient docente, UUID desafio, Map<String, Object> composicion) {
		return put(docente, BASE + "/challenges/{id}/composition", composicion, desafio);
	}

	/** Sin grupos, con esas entradas. */
	@SafeVarargs
	static RestTestClient.ResponseSpec componerCon(RestTestClient docente, UUID desafio, Map<String, Object>... entradas) {
		return componer(docente, desafio, composicion(List.of(entradas), List.of()));
	}

	/** Un desafío teórico en borrador, compuesto con esas entradas y publicado. */
	@SafeVarargs
	static UUID publicado(Desafios.Curso curso, Map<String, Object> datos, Map<String, Object>... entradas) {
		UUID desafio = Desafios.crear(curso.docente(), curso.cohorte().id(), datos);
		componerCon(curso.docente(), desafio, entradas).expectStatus().isOk();
		Desafios.publicar(curso.docente(), desafio).expectStatus().isOk();
		return desafio;
	}

	// --- El intento, del lado del alumno.

	static RestTestClient.ResponseSpec preguntas(RestTestClient alumno, UUID intento) {
		return get(alumno, BASE + "/attempts/{id}/questions", intento);
	}

	static RestTestClient.ResponseSpec responder(RestTestClient alumno, UUID intento, int posicion, Object respuesta) {
		return put(alumno, BASE + "/attempts/{id}/answers/{position}", Map.of("answer", respuesta), intento, posicion);
	}

	static RestTestClient.ResponseSpec revision(RestTestClient quien, UUID intento) {
		return get(quien, BASE + "/attempts/{id}/review", intento);
	}

	static String crudo(RestTestClient.ResponseSpec response) {
		return response.expectBody(String.class).returnResult().getResponseBody();
	}

	/** La pregunta del intento por su enunciado. */
	static Map<String, Object> porEnunciado(List<Map<String, Object>> preguntas, String enunciado) {
		return preguntas.stream().filter(p -> enunciado.equals(p.get("statement"))).findFirst().orElseThrow();
	}

	static Map<String, Object> cuerpo(RestTestClient.ResponseSpec response) {
		return body(response);
	}
}
