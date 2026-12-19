package com.aulaquest.reporting.domain.alert;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import com.aulaquest.reporting.domain.alert.ThresholdEvaluation.AlertChange;
import com.aulaquest.reporting.domain.alert.ThresholdEvaluation.Outcome;
import com.aulaquest.reporting.domain.alert.ThresholdEvaluation.Window;
import com.aulaquest.reporting.domain.alert.ThresholdEvaluation.WindowChange;
import org.junit.jupiter.api.Test;

import static com.aulaquest.reporting.domain.risk.Indicator.HIGH_RISK_STUDENTS_RATE;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterios 11 a 13 y 16 como regla: abrir, actualizar, cerrar, esperar o nada, con la duración. */
class ThresholdEvaluationTest {

	private static final Instant CREADO = Instant.parse("2027-05-20T10:00:00Z");
	private static final Instant T0 = Instant.parse("2027-05-20T15:00:00Z");
	private static final BigDecimal CUARENTA = new BigDecimal("40.00");
	private static final BigDecimal DIEZ = new BigDecimal("10.00");
	private static final ThresholdSettings MAXIMO_20 =
			new ThresholdSettings(HIGH_RISK_STUDENTS_RATE, null, new BigDecimal("20"), null);
	private static final ThresholdSettings MAXIMO_20_POR_30_MINUTOS =
			new ThresholdSettings(HIGH_RISK_STUDENTS_RATE, null, new BigDecimal("20"), 30);

	private static Outcome evaluar(ThresholdSettings settings, BigDecimal value, boolean abierta,
			Optional<Window> window, Instant now) {
		return ThresholdEvaluation.evaluate(settings, CREADO, value, abierta, window, now);
	}

	private static Optional<Window> desde(Instant since) {
		return Optional.of(new Window(since, CREADO));
	}

	@Test
	void criterio_11_fuera_de_rango_abre_y_con_una_abierta_la_actualiza() {
		assertThat(evaluar(MAXIMO_20, CUARENTA, false, Optional.empty(), T0))
				.isEqualTo(new Outcome(AlertChange.OPEN, WindowChange.KEEP));
		assertThat(evaluar(MAXIMO_20, CUARENTA, true, Optional.empty(), T0))
				.isEqualTo(new Outcome(AlertChange.UPDATE, WindowChange.KEEP));
	}

	@Test
	void criterio_12_dentro_del_rango_cierra_la_abierta_y_sin_alerta_no_hace_nada() {
		assertThat(evaluar(MAXIMO_20, DIEZ, true, Optional.empty(), T0))
				.isEqualTo(new Outcome(AlertChange.CLOSE, WindowChange.KEEP));
		assertThat(evaluar(MAXIMO_20, DIEZ, false, Optional.empty(), T0))
				.isEqualTo(new Outcome(AlertChange.NONE, WindowChange.KEEP));
		// En el borde está adentro.
		assertThat(evaluar(MAXIMO_20, new BigDecimal("20.00"), true, Optional.empty(), T0).alert())
				.isEqualTo(AlertChange.CLOSE);
	}

	@Test
	void criterio_13_con_duracion_de_30_minutos_a_los_28_espera_y_a_los_29_abre() {
		Outcome primera = evaluar(MAXIMO_20_POR_30_MINUTOS, CUARENTA, false, Optional.empty(), T0);
		assertThat(primera).isEqualTo(new Outcome(AlertChange.WAIT, WindowChange.START));

		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, CUARENTA, false, desde(T0), T0.plus(Duration.ofMinutes(15))))
				.isEqualTo(new Outcome(AlertChange.WAIT, WindowChange.KEEP));
		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, CUARENTA, false, desde(T0),
				T0.plus(Duration.ofMinutes(29)).minusMillis(1)).alert()).isEqualTo(AlertChange.WAIT);
		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, CUARENTA, false, desde(T0), T0.plus(Duration.ofMinutes(28))))
				.isEqualTo(new Outcome(AlertChange.WAIT, WindowChange.KEEP));
		// Un minuto de tolerancia: a los 29 ya abre.
		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, CUARENTA, false, desde(T0), T0.plus(Duration.ofMinutes(29))))
				.isEqualTo(new Outcome(AlertChange.OPEN, WindowChange.KEEP));
		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, CUARENTA, false, desde(T0), T0.plus(Duration.ofMinutes(30))))
				.isEqualTo(new Outcome(AlertChange.OPEN, WindowChange.KEEP));
	}

	@Test
	void si_vuelve_al_rango_la_cuenta_empieza_de_nuevo() {
		Instant vuelve = T0.plus(Duration.ofMinutes(15));
		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, DIEZ, false, desde(T0), vuelve))
				.isEqualTo(new Outcome(AlertChange.NONE, WindowChange.CLEAR));

		// Sin ventana guardada, vuelve a salir: empieza a contar ahora, no desde T0.
		Instant saleOtraVez = T0.plus(Duration.ofMinutes(30));
		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, CUARENTA, false, Optional.empty(), saleOtraVez))
				.isEqualTo(new Outcome(AlertChange.WAIT, WindowChange.START));
	}

	@Test
	void si_el_umbral_cambio_la_cuenta_empieza_de_nuevo() {
		Instant cambiado = T0.plus(Duration.ofMinutes(5));
		Optional<Window> deLaVersionAnterior = desde(T0);

		assertThat(ThresholdEvaluation.evaluate(MAXIMO_20_POR_30_MINUTOS, cambiado, CUARENTA, false,
				deLaVersionAnterior, T0.plus(Duration.ofMinutes(45))))
				.isEqualTo(new Outcome(AlertChange.WAIT, WindowChange.START));
	}

	@Test
	void una_alerta_abierta_sigue_cada_medicion_aunque_la_cuenta_se_reinicie() {
		Instant cambiado = T0.plus(Duration.ofMinutes(5));

		assertThat(ThresholdEvaluation.evaluate(MAXIMO_20_POR_30_MINUTOS, cambiado, CUARENTA, true, desde(T0),
				T0.plus(Duration.ofMinutes(15)))).isEqualTo(new Outcome(AlertChange.UPDATE, WindowChange.START));
		assertThat(evaluar(MAXIMO_20_POR_30_MINUTOS, DIEZ, true, desde(T0), T0.plus(Duration.ofMinutes(15))))
				.isEqualTo(new Outcome(AlertChange.CLOSE, WindowChange.CLEAR));
	}

	@Test
	void sin_duracion_una_ventana_que_quedo_de_antes_se_borra() {
		assertThat(evaluar(MAXIMO_20, CUARENTA, false, desde(T0), T0.plus(Duration.ofMinutes(1))))
				.isEqualTo(new Outcome(AlertChange.OPEN, WindowChange.CLEAR));
	}

	@Test
	void con_minimo_por_debajo_tambien_esta_fuera_de_rango() {
		ThresholdSettings minimo30 = new ThresholdSettings(HIGH_RISK_STUDENTS_RATE, new BigDecimal("30"), null, null);

		assertThat(evaluar(minimo30, DIEZ, false, Optional.empty(), T0).alert()).isEqualTo(AlertChange.OPEN);
		assertThat(evaluar(minimo30, CUARENTA, true, Optional.empty(), T0).alert()).isEqualTo(AlertChange.CLOSE);
	}
}
