package com.aulaquest.practical.domain.rules;

import java.math.BigDecimal;
import java.util.List;

import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.SuiteResult;
import com.aulaquest.practical.domain.rules.Score.Graded;
import com.aulaquest.practical.domain.rules.Score.SuitePoints;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La nota de 0 a 100 (criterios 19 y 20). */
class ScoreTest {

	private static final List<PlanSuite> PLAN = List.of(plan("basicos", 30), plan("bordes", 70));

	@Test
	void con_1_de_2_en_30_puntos_y_7_de_7_en_70_la_nota_es_85() {
		Graded nota = nota(PLAN, resultado("basicos", "1", "2"), resultado("bordes", "7", "7"));

		assertThat(nota.score()).isEqualTo(new BigDecimal("85.00"));
		assertThat(nota.suites()).containsExactly(new SuitePoints("basicos", 30, new BigDecimal("15.00")),
				new SuitePoints("bordes", 70, new BigDecimal("70.00")));
	}

	@Test
	void una_suite_que_no_vino_vale_0_y_una_que_no_esta_en_el_plan_no_cuenta() {
		Graded nota = nota(PLAN, resultado("bordes", "7", "7"), resultado("inventada", "1000", "1000"));

		assertThat(nota.score()).isEqualTo(new BigDecimal("70.00"));
		assertThat(nota.suites()).extracting(SuitePoints::suiteId).containsExactly("basicos", "bordes");
	}

	/** Los puntos del worker no pesan: solo la fracción que sale de ellos. */
	@Test
	void pesan_los_puntos_del_plan_y_no_los_que_informa_el_worker() {
		assertThat(nota(PLAN, resultado("basicos", "900", "900"), resultado("bordes", "0", "5")).score())
				.isEqualTo(new BigDecimal("30.00"));
	}

	@Test
	void con_mas_obtenidos_que_maximos_la_suite_cuenta_completa_y_no_mas() {
		assertThat(nota(PLAN, resultado("basicos", "50", "2")).score()).isEqualTo(new BigDecimal("30.00"));
	}

	@Test
	void sin_maximo_sin_puntos_o_con_obtenidos_negativos_la_suite_vale_0() {
		assertThat(nota(PLAN, resultado("basicos", "1", "0"), resultado("bordes", "-1", "2")).score())
				.isEqualTo(new BigDecimal("0.00"));
		assertThat(nota(PLAN, new SuiteResult("basicos", null, BigDecimal.ONE, 0, 0),
				new SuiteResult("bordes", BigDecimal.ONE, null, 0, 0)).score()).isEqualTo(new BigDecimal("0.00"));
	}

	@Test
	void una_suite_repetida_invalida_el_resultado_aunque_no_sea_del_plan() {
		assertThat(Score.of(Outcome.COMPLETED, PLAN,
				List.of(resultado("basicos", "1", "1"), resultado("basicos", "1", "1")))).isEmpty();
		assertThat(Score.of(Outcome.COMPLETED, PLAN,
				List.of(resultado("otra", "1", "1"), resultado("otra", "0", "1")))).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(value = Outcome.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
	void una_corrida_cortada_o_rechazada_da_0_aunque_traiga_puntos(Outcome outcome) {
		Graded nota = Score.of(outcome, PLAN, List.of(resultado("basicos", "2", "2"))).orElseThrow();

		assertThat(nota.score()).isEqualTo(new BigDecimal("0.00"));
		assertThat(nota.suites()).extracting(SuitePoints::earnedPoints)
				.containsExactly(new BigDecimal("0.00"), new BigDecimal("0.00"));
	}

	@Test
	void la_mitad_se_redondea_hacia_arriba() {
		assertThat(nota(List.of(plan("a", 1)), resultado("a", "123.45", "1000")).score())
				.isEqualTo(new BigDecimal("12.35"));
		assertThat(nota(List.of(plan("a", 1)), resultado("a", "2", "3")).score()).isEqualTo(new BigDecimal("66.67"));
	}

	/** Cada suite aporta 0,00005 puntos: redondeadas por separado darían 0; la nota es 0,005, que sube a 0,01. */
	@Test
	void se_redondea_una_sola_vez_al_final() {
		Graded nota = nota(List.of(plan("a", 1), plan("b", 1)), resultado("a", "0.05", "1000"),
				resultado("b", "0.05", "1000"));

		assertThat(nota.score()).isEqualTo(new BigDecimal("0.01"));
		assertThat(nota.suites()).extracting(SuitePoints::earnedPoints)
				.containsExactly(new BigDecimal("0.00"), new BigDecimal("0.00"));
	}

	@Test
	void un_plan_sin_suites_no_se_puede_calificar() {
		assertThatThrownBy(() -> Score.of(Outcome.COMPLETED, List.of(), List.of()))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static Graded nota(List<PlanSuite> plan, SuiteResult... resultados) {
		return Score.of(Outcome.COMPLETED, plan, List.of(resultados)).orElseThrow();
	}

	private static PlanSuite plan(String id, int puntos) {
		return new PlanSuite(id, List.of("Test"), 30, puntos);
	}

	private static SuiteResult resultado(String id, String obtenidos, String maximos) {
		return new SuiteResult(id, new BigDecimal(obtenidos), new BigDecimal(maximos), 0, 0);
	}
}
