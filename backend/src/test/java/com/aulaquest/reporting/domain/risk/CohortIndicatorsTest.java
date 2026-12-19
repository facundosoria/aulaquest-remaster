package com.aulaquest.reporting.domain.risk;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static com.aulaquest.reporting.domain.risk.Indicator.DROPOUT_RATE;
import static com.aulaquest.reporting.domain.risk.Indicator.FAILURE_RATE;
import static com.aulaquest.reporting.domain.risk.Indicator.HIGH_RISK_STUDENTS_RATE;
import static com.aulaquest.reporting.domain.risk.Indicator.INACTIVITY_DAYS;
import static org.assertj.core.api.Assertions.assertThat;

/** Los cuatro indicadores, la tasa de aprobación y la distribución de una cohorte. */
class CohortIndicatorsTest {

	private static final Instant AHORA = Instant.parse("2027-05-20T15:00:00Z");
	private static final Instant AYER = AHORA.minus(Duration.ofDays(1));

	private static StudentProgress alumno(int aprobados, int fallados, Instant ultimaActividad) {
		return new StudentProgress(aprobados + fallados, aprobados, fallados, 0, ultimaActividad, AYER);
	}

	private static BigDecimal valor(Indicator indicator, List<StudentProgress> students) {
		return CohortIndicators.measure(indicator, students, AHORA).orElseThrow();
	}

	@Test
	void una_cohorte_sin_alumnos_no_se_mide() {
		for (Indicator indicator : Indicator.values()) {
			assertThat(CohortIndicators.measure(indicator, List.of(), AHORA)).isEmpty();
		}
		assertThat(CohortIndicators.approvalRate(List.of())).isEmpty();
		assertThat(CohortIndicators.distribution(List.of()))
				.isEqualTo(Map.of(RiskLevel.GREEN, 0, RiskLevel.YELLOW, 0, RiskLevel.RED, 0));
	}

	@Test
	void la_tasa_de_fallos_es_de_toda_la_cohorte_y_sin_resueltos_es_cero() {
		List<StudentProgress> cohorte = List.of(alumno(1, 2, AYER), alumno(4, 0, AYER), alumno(0, 0, null));

		assertThat(valor(FAILURE_RATE, cohorte)).isEqualByComparingTo("28.57");
		assertThat(valor(FAILURE_RATE, cohorte).scale()).isEqualTo(2);
		assertThat(valor(FAILURE_RATE, List.of(StudentProgress.withoutActivity(AYER)))).isEqualByComparingTo("0.00");
	}

	@Test
	void los_dias_sin_actividad_son_los_del_que_hace_mas_entre_los_que_tuvieron_alguna() {
		// El tercero se inscribió hace 40 días y nunca hizo nada: no cuenta.
		List<StudentProgress> cohorte = List.of(
				alumno(1, 0, AHORA.minus(Duration.ofDays(3).plusHours(5))),
				alumno(1, 0, AHORA.minus(Duration.ofDays(8).plusHours(23))),
				StudentProgress.withoutActivity(AHORA.minus(Duration.ofDays(40))));

		assertThat(valor(INACTIVITY_DAYS, cohorte)).isEqualByComparingTo("8.00");
	}

	@Test
	void si_nadie_tuvo_actividad_los_dias_sin_actividad_son_cero() {
		List<StudentProgress> cohorte = List.of(StudentProgress.withoutActivity(AHORA.minus(Duration.ofDays(40))),
				StudentProgress.withoutActivity(AYER));

		assertThat(valor(INACTIVITY_DAYS, cohorte)).isEqualByComparingTo("0.00");
		assertThat(valor(FAILURE_RATE, cohorte)).isEqualByComparingTo("0.00");
	}

	@Test
	void los_alumnos_en_riesgo_alto_son_el_porcentaje_en_rojo() {
		// Dos de cinco en rojo (uno por fallos, otro por 11 días inscripto sin hacer nada): 40%.
		List<StudentProgress> cohorte = List.of(alumno(0, 3, AYER),
				StudentProgress.withoutActivity(AHORA.minus(Duration.ofDays(11))),
				alumno(3, 0, AYER), StudentProgress.withoutActivity(AYER), StudentProgress.withoutActivity(AYER));

		assertThat(valor(HIGH_RISK_STUDENTS_RATE, cohorte)).isEqualByComparingTo("40.00");
	}

	@Test
	void el_abandono_es_el_porcentaje_sin_ningun_intento() {
		List<StudentProgress> cohorte = List.of(alumno(1, 0, AYER), StudentProgress.withoutActivity(AYER),
				StudentProgress.withoutActivity(AYER));

		assertThat(valor(DROPOUT_RATE, cohorte)).isEqualByComparingTo("66.67");
		assertThat(valor(DROPOUT_RATE, List.of(StudentProgress.withoutActivity(AYER)))).isEqualByComparingTo("100.00");
	}

	@Test
	void si_todos_estan_sin_intentos_el_abandono_es_cien_y_no_hay_tasa_de_aprobacion() {
		List<StudentProgress> cohorte = List.of(StudentProgress.withoutActivity(AYER),
				StudentProgress.withoutActivity(AYER));

		assertThat(valor(DROPOUT_RATE, cohorte)).isEqualByComparingTo("100.00");
		assertThat(valor(HIGH_RISK_STUDENTS_RATE, cohorte)).isEqualByComparingTo("0.00");
		assertThat(CohortIndicators.approvalRate(cohorte)).isEmpty();
	}

	@Test
	void la_tasa_de_aprobacion_es_aprobados_sobre_resueltos_con_dos_decimales() {
		List<StudentProgress> cohorte = List.of(alumno(1, 2, AYER), alumno(1, 0, AYER), alumno(0, 0, null));

		assertThat(CohortIndicators.approvalRate(cohorte)).hasValueSatisfying(rate -> {
			assertThat(rate).isEqualByComparingTo("50.00");
			assertThat(rate.scale()).isEqualTo(2);
		});
		assertThat(CohortIndicators.approvalRate(List.of(alumno(2, 1, AYER)))).hasValue(new BigDecimal("66.67"));
	}

	@Test
	void la_distribucion_tiene_los_tres_niveles() {
		List<RiskAssessment> niveles = List.of(new RiskAssessment(RiskLevel.RED, List.of()),
				new RiskAssessment(RiskLevel.RED, List.of()), new RiskAssessment(RiskLevel.GREEN, List.of()));

		assertThat(CohortIndicators.distribution(niveles))
				.isEqualTo(Map.of(RiskLevel.GREEN, 1, RiskLevel.YELLOW, 0, RiskLevel.RED, 2));
	}
}
