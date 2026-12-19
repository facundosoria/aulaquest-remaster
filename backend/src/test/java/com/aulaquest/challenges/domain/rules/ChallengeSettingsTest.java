package com.aulaquest.challenges.domain.rules;

import java.time.Instant;

import com.aulaquest.challenges.spi.CorrectionRelease;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los límites de la configuración en el borde (criterio 2). */
class ChallengeSettingsTest {

	private static final String HANGUL = "한";

	@Test
	void por_defecto_sin_reintentos_umbral_60_la_mejor_y_al_aprobar() {
		ChallengeSettings settings = ChallengeSettings.defaults(Difficulty.MEDIUM);
		assertThat(settings.retries()).isZero();
		assertThat(settings.approvalThreshold()).isEqualTo(60);
		assertThat(settings.countedAttempt()).isEqualTo(CountedAttempt.BEST);
		assertThat(settings.correctionRelease()).isEqualTo(CorrectionRelease.ON_PASS);
		assertThat(settings.mandatory()).isFalse();
	}

	@Test
	void el_titulo_se_recorta_y_cuenta_caracteres_hasta_100_tambien_en_hangul() {
		assertThat(ChallengeSettings.title("  " + "a".repeat(100) + "  ")).hasSize(100);
		assertThat(ChallengeSettings.title(HANGUL.repeat(100))).isEqualTo(HANGUL.repeat(100));
		// Un emoji son dos char y un solo carácter.
		assertThat(ChallengeSettings.title("😀".repeat(100))).hasSize(200);
		invalido(() -> ChallengeSettings.title("a".repeat(101)));
		invalido(() -> ChallengeSettings.title(HANGUL.repeat(101)));
		invalido(() -> ChallengeSettings.title("   "));
		invalido(() -> ChallengeSettings.title(null));
	}

	@Test
	void la_descripcion_llega_a_20000_y_vacia_es_sin_descripcion() {
		assertThat(ChallengeSettings.description(HANGUL.repeat(20_000))).hasSize(20_000);
		assertThat(ChallengeSettings.description("😀".repeat(20_000))).hasSize(40_000);
		invalido(() -> ChallengeSettings.description("a".repeat(20_001)));
		assertThat(ChallengeSettings.description("  ")).isNull();
		assertThat(ChallengeSettings.description(null)).isNull();
	}

	@Test
	void los_reintentos_llegan_al_techo_de_par13_y_no_uno_mas() {
		assertThat(con(3, 60, null, null, null).withinRetryCeiling(3).retries()).isEqualTo(3);
		invalido(() -> con(4, 60, null, null, null).withinRetryCeiling(3));
		invalido(() -> con(-1, 60, null, null, null));
	}

	@Test
	void el_umbral_va_de_0_a_100() {
		assertThat(con(0, 0, null, null, null).approvalThreshold()).isZero();
		assertThat(con(0, 100, null, null, null).approvalThreshold()).isEqualTo(100);
		invalido(() -> con(0, 101, null, null, null));
		invalido(() -> con(0, -1, null, null, null));
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 10_080})
	void el_tiempo_por_intento_pasa_en_los_bordes(int minutos) {
		assertThat(con(0, 60, minutos, null, null).timeLimitMinutes()).isEqualTo(minutos);
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 10_081})
	void el_tiempo_por_intento_no_pasa_afuera(int minutos) {
		invalido(() -> con(0, 60, minutos, null, null));
	}

	@Test
	void monedas_y_xp_llegan_a_100000() {
		assertThat(con(0, 60, null, 100_000, 100_000).coins()).isEqualTo(100_000);
		assertThat(con(0, 60, null, 0, 0).xp()).isZero();
		invalido(() -> con(0, 60, null, 100_001, null));
		invalido(() -> con(0, 60, null, null, 100_001));
		invalido(() -> con(0, 60, null, -1, null));
	}

	@Test
	void el_vencimiento_tiene_que_estar_en_el_futuro() {
		Instant ahora = Instant.parse("2026-12-19T12:00:00Z");
		assertThat(ChallengeSettings.futureDueAt(ahora.plusSeconds(1), ahora)).isEqualTo(ahora.plusSeconds(1));
		assertThat(ChallengeSettings.futureDueAt(null, ahora)).isNull();
		invalido(() -> ChallengeSettings.futureDueAt(ahora, ahora));
		invalido(() -> ChallengeSettings.futureDueAt(ahora.minusSeconds(1), ahora));
	}

	@Test
	void sin_dificultad_no_hay_configuracion() {
		invalido(() -> new ChallengeSettings(null, false, 0, 60, null, null, null, null, CountedAttempt.BEST,
				CorrectionRelease.ON_PASS));
	}

	private static ChallengeSettings con(int retries, int umbral, Integer minutos, Integer monedas, Integer xp) {
		return new ChallengeSettings(Difficulty.MEDIUM, false, retries, umbral, minutos, null, monedas, xp,
				CountedAttempt.BEST, CorrectionRelease.ON_PASS);
	}

	private static void invalido(Runnable accion) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
