package com.aulaquest.reporting.domain.alert;

import java.math.BigDecimal;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.reporting.domain.risk.Indicator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static com.aulaquest.reporting.domain.risk.Indicator.DROPOUT_RATE;
import static com.aulaquest.reporting.domain.risk.Indicator.FAILURE_RATE;
import static com.aulaquest.reporting.domain.risk.Indicator.HIGH_RISK_STUDENTS_RATE;
import static com.aulaquest.reporting.domain.risk.Indicator.INACTIVITY_DAYS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

/** Criterio 10 y las reglas de un umbral: rango, porcentajes, duración y lo que no se cambia. */
class ThresholdTest {

	private static BigDecimal n(String value) {
		return new BigDecimal(value);
	}

	private static void rechaza(Executable creation) {
		assertThatThrownBy(creation::execute).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}

	@Test
	void criterio_10_sin_limites_minimo_mayor_porcentaje_de_120_o_diez_minutos_es_400() {
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, null, null));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, n("50"), n("40"), null));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("120"), null));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), 10));
	}

	@Test
	void hace_falta_el_indicador() {
		rechaza(() -> new ThresholdSettings(null, null, n("20"), null));
	}

	@Test
	void alcanza_con_un_limite_y_minimo_igual_al_maximo_vale() {
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(FAILURE_RATE, n("10"), null, null));
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(FAILURE_RATE, null, n("10"), null));
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(FAILURE_RATE, n("10"), n("10"), null));
	}

	@Test
	void ningun_limite_es_negativo() {
		rechaza(() -> new ThresholdSettings(INACTIVITY_DAYS, n("-1"), null, null));
		rechaza(() -> new ThresholdSettings(INACTIVITY_DAYS, null, n("-0.01"), null));
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(INACTIVITY_DAYS, n("0"), n("0"), null));
	}

	@Test
	void los_porcentajes_llegan_hasta_cien_y_los_dias_hasta_lo_que_entra_en_la_columna() {
		for (Indicator percent : new Indicator[] { FAILURE_RATE, HIGH_RISK_STUDENTS_RATE, DROPOUT_RATE }) {
			assertThatNoException().isThrownBy(() -> new ThresholdSettings(percent, n("100"), n("100.00"), null));
			rechaza(() -> new ThresholdSettings(percent, null, n("100.01"), null));
			rechaza(() -> new ThresholdSettings(percent, n("100.01"), null, null));
		}
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(INACTIVITY_DAYS, null, n("120"), null));
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(INACTIVITY_DAYS, null, n("99999999.99"), null));
		rechaza(() -> new ThresholdSettings(INACTIVITY_DAYS, null, n("100000000"), null));
		rechaza(() -> new ThresholdSettings(INACTIVITY_DAYS, null, n("1E+30"), null));
	}

	@Test
	void los_limites_llevan_hasta_dos_decimales_y_se_guardan_con_dos() {
		ThresholdSettings settings = new ThresholdSettings(FAILURE_RATE, n("10.5"), n("20.100"), null);

		assertThat(settings.minValue()).isEqualTo(n("10.50"));
		assertThat(settings.maxValue()).isEqualTo(n("20.10"));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20.001"), null));
	}

	@Test
	void la_duracion_va_de_15_a_un_ano_de_a_15_minutos() {
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), 15));
		assertThatNoException().isThrownBy(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), 525_600));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), 0));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), -15));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), 14));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), 20));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), 525_615));
		rechaza(() -> new ThresholdSettings(FAILURE_RATE, null, n("20"), Integer.MAX_VALUE));
	}

	@Test
	void la_duracion_que_llega_de_afuera_tiene_que_ser_entera_y_no_se_trunca() {
		rechaza(() -> ThresholdSettings.durationMinutes(n("15.5")));
		rechaza(() -> ThresholdSettings.durationMinutes(n("30.01")));
		rechaza(() -> ThresholdSettings.durationMinutes(n("1E+12")));
		rechaza(() -> ThresholdSettings.durationMinutes(n("-1E+12")));
		assertThat(ThresholdSettings.durationMinutes(n("15.0"))).isEqualTo(15);
		assertThat(ThresholdSettings.durationMinutes(n("3E+1"))).isEqualTo(30);
		assertThat(ThresholdSettings.durationMinutes(null)).isNull();
	}

	@Test
	void fuera_de_rango_es_menor_que_el_minimo_o_mayor_que_el_maximo() {
		ThresholdSettings settings = new ThresholdSettings(FAILURE_RATE, n("10"), n("20"), null);

		assertThat(settings.outOfRange(n("9.99"))).isTrue();
		assertThat(settings.outOfRange(n("10"))).isFalse();
		assertThat(settings.outOfRange(n("20.00"))).isFalse();
		assertThat(settings.outOfRange(n("20.01"))).isTrue();
		assertThat(new ThresholdSettings(FAILURE_RATE, null, n("20"), null).outOfRange(n("0"))).isFalse();
		assertThat(new ThresholdSettings(FAILURE_RATE, n("10"), null, null).outOfRange(n("100"))).isFalse();
	}

	@Test
	void el_indicador_y_la_cohorte_no_se_cambian() {
		UUID cohorte = UUID.randomUUID();
		ThresholdTarget deUnaCohorte = new ThresholdTarget(FAILURE_RATE, cohorte);
		ThresholdTarget deTodas = new ThresholdTarget(FAILURE_RATE, null);

		assertThatNoException().isThrownBy(() -> deUnaCohorte.requireUnchanged(null, null));
		assertThatNoException().isThrownBy(() -> deUnaCohorte.requireUnchanged(FAILURE_RATE, cohorte));
		rechaza(() -> deUnaCohorte.requireUnchanged(DROPOUT_RATE, null));
		rechaza(() -> deUnaCohorte.requireUnchanged(null, UUID.randomUUID()));
		rechaza(() -> deTodas.requireUnchanged(null, cohorte));
	}
}
