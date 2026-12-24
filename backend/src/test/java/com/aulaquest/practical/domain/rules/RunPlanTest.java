package com.aulaquest.practical.domain.rules;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El JSON del plan de corrida y de las suites guardadas. */
class RunPlanTest {

	private static final List<PlanSuite> SUITES = List.of(
			new PlanSuite("basicos", List.of("CalculadoraTest", "con \"comillas\" y \\ 한"), 30, 30),
			new PlanSuite("bordes", List.of("BordesTest"), 45, 70));

	private static final String LISTA = "[{\"id\":\"basicos\",\"selectors\":[\"CalculadoraTest\","
			+ "\"con \\\"comillas\\\" y \\\\ 한\"],\"timeoutSeconds\":30,\"points\":30},"
			+ "{\"id\":\"bordes\",\"selectors\":[\"BordesTest\"],\"timeoutSeconds\":45,\"points\":70}]";

	@Test
	void el_plan_tiene_la_forma_del_plan_y_siempre_los_mismos_bytes() {
		assertThat(RunPlan.json(SUITES)).isEqualTo("{\"schema\":1,\"stripComponents\":1,\"suites\":" + LISTA + "}");
	}

	/** El de la prueba de la solución (grading-confianza): el de las entregas sigue siendo el de arriba. */
	@Test
	void el_plan_de_la_solucion_es_schema_2_y_la_pide() {
		assertThat(RunPlan.referenceJson(SUITES))
				.isEqualTo("{\"schema\":2,\"stripComponents\":1,\"solution\":\"REFERENCE\",\"suites\":" + LISTA + "}");
	}

	@Test
	void las_suites_guardadas_se_leen_como_se_escribieron_en_cualquier_orden_de_claves() {
		assertThat(RunPlan.readSuites(RunPlan.suitesJson(SUITES))).isEqualTo(SUITES);
		assertThat(RunPlan.readSuites("[{\"id\": \"a\", \"points\": 2, \"selectors\": [\"x\"], \"timeoutSeconds\": 1}]"))
				.containsExactly(new PlanSuite("a", List.of("x"), 1, 2));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{}",
			"[",
			"[] []",
			"[1]",
			"[{\"id\":\"a\",\"selectors\":[\"x\"],\"timeoutSeconds\":1}]",
			"[{\"id\":\"a\",\"selectors\":[1],\"timeoutSeconds\":1,\"points\":2}]",
			"[{\"id\":\"a\",\"id\":\"b\",\"selectors\":[\"x\"],\"timeoutSeconds\":1,\"points\":2}]",
			"[{\"id\":\"a\",\"selectors\":[\"x\"],\"timeoutSeconds\":1,\"points\":2,\"otra\":1}]",
	})
	void lo_guardado_sin_esa_forma_es_un_error(String json) {
		assertThatThrownBy(() -> RunPlan.readSuites(json)).isInstanceOf(IllegalStateException.class);
	}

	/**
	 * Es el texto que devuelve PostgreSQL para esta lista como {@code jsonb}: un espacio tras cada ':' y ','.
	 */
	@Test
	void el_tamano_guardado_es_el_del_texto_de_jsonb() {
		String jsonb = "[{\"id\": \"basicos\", \"points\": 30, \"selectors\": [\"CalculadoraTest\", "
				+ "\"con \\\"comillas\\\" y \\\\ 한\"], \"timeoutSeconds\": 30}, "
				+ "{\"id\": \"bordes\", \"points\": 70, \"selectors\": [\"BordesTest\"], \"timeoutSeconds\": 45}]";

		assertThat(RunPlan.storedBytes(SUITES)).isEqualTo(jsonb.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
	}
}
