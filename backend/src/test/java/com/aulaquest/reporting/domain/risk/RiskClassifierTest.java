package com.aulaquest.reporting.domain.risk;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import static com.aulaquest.reporting.domain.risk.RiskFactor.APPROVAL_RATE_GE_70;
import static com.aulaquest.reporting.domain.risk.RiskFactor.FAILURE_RATE_40_TO_60;
import static com.aulaquest.reporting.domain.risk.RiskFactor.FAILURE_RATE_GT_60;
import static com.aulaquest.reporting.domain.risk.RiskFactor.INACTIVITY_5_TO_10_DAYS;
import static com.aulaquest.reporting.domain.risk.RiskFactor.INACTIVITY_GT_10_DAYS;
import static com.aulaquest.reporting.domain.risk.RiskFactor.INSUFFICIENT_SAMPLE;
import static com.aulaquest.reporting.domain.risk.RiskFactor.LIVES_EXHAUSTED;
import static com.aulaquest.reporting.domain.risk.RiskFactor.MODERATE_PERFORMANCE_GAP;
import static com.aulaquest.reporting.domain.risk.RiskLevel.GREEN;
import static com.aulaquest.reporting.domain.risk.RiskLevel.RED;
import static com.aulaquest.reporting.domain.risk.RiskLevel.YELLOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Criterios 1 a 4 y cada borde de la regla: 3 resueltos, 40%, 60%, 70%, 5 y 10 días. */
class RiskClassifierTest {

	private static final Instant AHORA = Instant.parse("2027-05-20T15:00:00Z");
	private static final Instant HACE_UN_MES = AHORA.minus(Duration.ofDays(30));

	/** Inscripto hace un mes, con actividad hace {@code inactivo} y esos desafíos resueltos. */
	private static StudentProgress alumno(int aprobados, int fallados, Duration inactivo) {
		return new StudentProgress(aprobados + fallados, aprobados, fallados, 0, AHORA.minus(inactivo), HACE_UN_MES);
	}

	private static RiskAssessment riesgo(StudentProgress student) {
		return RiskClassifier.classify(student, AHORA);
	}

	@Test
	void criterio_1_con_dos_resueltos_la_muestra_no_alcanza_y_es_verde() {
		assertThat(riesgo(alumno(0, 2, Duration.ofDays(2))))
				.isEqualTo(new RiskAssessment(GREEN, List.of(INSUFFICIENT_SAMPLE)));
	}

	@Test
	void criterio_2_siete_fallados_de_diez_es_rojo() {
		assertThat(riesgo(alumno(3, 7, Duration.ofDays(1))))
				.isEqualTo(new RiskAssessment(RED, List.of(FAILURE_RATE_GT_60)));
	}

	@Test
	void criterio_3_sin_actividad_cuenta_desde_la_inscripcion() {
		assertThat(riesgo(StudentProgress.withoutActivity(AHORA.minus(Duration.ofDays(11)))))
				.isEqualTo(new RiskAssessment(RED, List.of(INACTIVITY_GT_10_DAYS)));
		assertThat(riesgo(StudentProgress.withoutActivity(AHORA.minus(Duration.ofDays(6)))))
				.isEqualTo(new RiskAssessment(YELLOW, List.of(INACTIVITY_5_TO_10_DAYS, INSUFFICIENT_SAMPLE)));
	}

	@Test
	void criterio_4_con_veinte_resueltos_y_actividad_de_ayer() {
		Duration ayer = Duration.ofDays(1);

		assertThat(riesgo(alumno(13, 7, ayer)))
				.isEqualTo(new RiskAssessment(YELLOW, List.of(MODERATE_PERFORMANCE_GAP)));
		assertThat(riesgo(alumno(12, 8, ayer)))
				.isEqualTo(new RiskAssessment(YELLOW, List.of(FAILURE_RATE_40_TO_60)));
		assertThat(riesgo(alumno(14, 6, ayer)))
				.isEqualTo(new RiskAssessment(GREEN, List.of(APPROVAL_RATE_GE_70)));
	}

	@Test
	void la_muestra_alcanza_desde_tres_resueltos() {
		// Todos fallados: con dos no se mira la tasa, con tres es rojo.
		assertThat(riesgo(alumno(0, 2, Duration.ZERO)).level()).isEqualTo(GREEN);
		assertThat(riesgo(alumno(0, 3, Duration.ZERO)))
				.isEqualTo(new RiskAssessment(RED, List.of(FAILURE_RATE_GT_60)));
	}

	@Test
	void sesenta_por_ciento_de_fallos_es_amarillo_y_un_poco_mas_es_rojo() {
		assertThat(riesgo(alumno(4, 6, Duration.ZERO)))
				.isEqualTo(new RiskAssessment(YELLOW, List.of(FAILURE_RATE_40_TO_60)));
		// 61 de 100.
		assertThat(riesgo(alumno(39, 61, Duration.ZERO)).level()).isEqualTo(RED);
		// 601 de 1000: apenas más de 60%.
		assertThat(riesgo(alumno(399, 601, Duration.ZERO)).factors()).containsExactly(FAILURE_RATE_GT_60);
	}

	@Test
	void cuarenta_por_ciento_de_fallos_es_amarillo_y_un_poco_menos_no() {
		assertThat(riesgo(alumno(6, 4, Duration.ZERO)).factors()).containsExactly(FAILURE_RATE_40_TO_60);
		// 399 de 1000: menos de 40% de fallos y 60,1% de aprobados.
		assertThat(riesgo(alumno(601, 399, Duration.ZERO)).factors()).containsExactly(MODERATE_PERFORMANCE_GAP);
	}

	@Test
	void setenta_por_ciento_de_aprobados_es_verde_y_un_poco_menos_es_amarillo() {
		assertThat(riesgo(alumno(7, 3, Duration.ZERO)))
				.isEqualTo(new RiskAssessment(GREEN, List.of(APPROVAL_RATE_GE_70)));
		assertThat(riesgo(alumno(699, 301, Duration.ZERO)))
				.isEqualTo(new RiskAssessment(YELLOW, List.of(MODERATE_PERFORMANCE_GAP)));
	}

	@Test
	void cinco_dias_justos_sin_actividad_es_amarillo_y_un_segundo_menos_no() {
		assertThat(riesgo(alumno(9, 1, Duration.ofDays(5))))
				.isEqualTo(new RiskAssessment(YELLOW, List.of(INACTIVITY_5_TO_10_DAYS)));
		assertThat(riesgo(alumno(9, 1, Duration.ofDays(5).minusSeconds(1))))
				.isEqualTo(new RiskAssessment(GREEN, List.of(APPROVAL_RATE_GE_70)));
	}

	@Test
	void diez_dias_justos_sin_actividad_es_amarillo_y_un_segundo_mas_es_rojo() {
		assertThat(riesgo(alumno(9, 1, Duration.ofDays(10))).level()).isEqualTo(YELLOW);
		assertThat(riesgo(alumno(9, 1, Duration.ofDays(10).plusSeconds(1))))
				.isEqualTo(new RiskAssessment(RED, List.of(INACTIVITY_GT_10_DAYS)));
	}

	@Test
	void en_rojo_y_en_amarillo_se_juntan_todos_los_factores_del_nivel() {
		assertThat(riesgo(alumno(1, 9, Duration.ofDays(12))).factors())
				.containsExactly(INACTIVITY_GT_10_DAYS, FAILURE_RATE_GT_60);
		assertThat(riesgo(alumno(5, 5, Duration.ofDays(7))).factors())
				.containsExactly(INACTIVITY_5_TO_10_DAYS, FAILURE_RATE_40_TO_60);
	}

	@Test
	void agotar_las_vidas_no_cuenta_salvo_que_el_factor_este_prendido() {
		StudentProgress sinVidas = new StudentProgress(10, 9, 1, 2, AHORA, HACE_UN_MES);

		assertThat(riesgo(sinVidas).level()).isEqualTo(GREEN);
		assertThat(RiskClassifier.classify(sinVidas, AHORA, true))
				.isEqualTo(new RiskAssessment(RED, List.of(LIVES_EXHAUSTED)));
	}

	@Test
	void una_actividad_en_el_futuro_cuenta_como_recien_hecha() {
		assertThat(riesgo(alumno(9, 1, Duration.ofDays(-3))).level()).isEqualTo(GREEN);
	}

	@Test
	void la_actividad_no_tiene_contadores_negativos_ni_le_falta_la_inscripcion() {
		assertThatThrownBy(() -> new StudentProgress(-1, 0, 0, 0, null, AHORA))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new StudentProgress(0, 0, 0, 0, null, null)).isInstanceOf(NullPointerException.class);
	}
}
