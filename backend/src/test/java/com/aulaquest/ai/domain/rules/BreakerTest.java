package com.aulaquest.ai.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class BreakerTest {

	private Instant now = Instant.parse("2026-12-21T10:00:00Z");

	private final Clock clock = new Clock() {
		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	};

	private final Breaker breaker = new Breaker(clock, 5, 50, Duration.ofSeconds(30));

	private void call(boolean ok) {
		Breaker.Permit permit = breaker.tryAcquire().orElseThrow();
		if (ok) {
			permit.success();
		} else {
			permit.failure();
		}
	}

	private void open() {
		call(true);
		call(true);
		call(false);
		call(false);
		call(false);
	}

	private void advance(long seconds) {
		now = now.plusSeconds(seconds);
	}

	@Test
	void con_menos_de_cinco_llamadas_no_se_abre_y_con_cinco_y_tres_fallas_si() {
		for (int i = 0; i < 4; i++) {
			call(false);
		}
		assertThat(breaker.tryAcquire()).isPresent();

		call(false);
		assertThat(breaker.tryAcquire()).isEmpty();
	}

	@Test
	void abre_justo_en_la_mitad_y_no_por_debajo() {
		for (boolean ok : new boolean[] { true, true, true, true, true, false, false, false, false }) {
			call(ok);
		}
		assertThat(breaker.tryAcquire()).isPresent();

		call(false);
		assertThat(breaker.tryAcquire()).isEmpty();
	}

	@Test
	void solo_mira_las_ultimas_diez() {
		for (int i = 0; i < 100; i++) {
			call(true);
		}
		for (int i = 0; i < 5; i++) {
			call(false);
		}

		assertThat(breaker.tryAcquire()).isEmpty();
	}

	@Test
	void a_los_30_segundos_deja_pasar_una_sola_y_si_anda_se_cierra() {
		open();
		advance(29);
		assertThat(breaker.tryAcquire()).isEmpty();

		advance(1);
		Breaker.Permit probe = breaker.tryAcquire().orElseThrow();
		assertThat(breaker.tryAcquire()).isEmpty();

		probe.success();
		assertThat(breaker.tryAcquire()).isPresent();
		// Se cierra limpio: una falla suelta no lo vuelve a abrir.
		call(false);
		assertThat(breaker.tryAcquire()).isPresent();
	}

	@Test
	void si_la_de_prueba_falla_vuelve_a_abrirse_otros_30_segundos() {
		open();
		advance(30);
		call(false);

		advance(29);
		assertThat(breaker.tryAcquire()).isEmpty();
		advance(1);
		assertThat(breaker.tryAcquire()).isPresent();
	}

	@Test
	void una_prueba_que_no_informa_no_lo_deja_abierto_para_siempre_y_su_resultado_tardio_no_cuenta() {
		open();
		advance(30);
		Breaker.Permit lost = breaker.tryAcquire().orElseThrow();
		advance(30);
		Breaker.Permit second = breaker.tryAcquire().orElseThrow();

		lost.success();
		assertThat(breaker.tryAcquire()).isEmpty();
		second.success();
		assertThat(breaker.tryAcquire()).isPresent();
	}

	@Test
	void lo_que_informa_una_llamada_anterior_a_la_apertura_no_cuenta() {
		Breaker.Permit old = breaker.tryAcquire().orElseThrow();
		open();

		old.success();
		assertThat(breaker.tryAcquire()).isEmpty();
	}
}
