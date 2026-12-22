package com.aulaquest.practical.domain.rules;

import java.time.Instant;

import com.aulaquest.practical.domain.rules.SaveWindow.Decision;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Hasta 60 guardados por hora por intento (criterio 15). */
class SaveWindowTest {

	private static final Instant INICIO = Instant.parse("2026-12-21T12:00:00Z");

	@Test
	void el_primer_guardado_abre_la_ventana() {
		assertThat(SaveWindow.next(null, 0, INICIO)).isEqualTo(new Decision(true, INICIO, 1, 0));
	}

	@Test
	void el_guardado_60_entra_y_el_61_no() {
		Instant despues = INICIO.plusSeconds(600);

		assertThat(SaveWindow.next(INICIO, 59, despues)).isEqualTo(new Decision(true, INICIO, 60, 0));
		assertThat(SaveWindow.next(INICIO, 60, despues)).isEqualTo(new Decision(false, INICIO, 60, 3000));
	}

	@Test
	void con_el_cupo_lleno_la_espera_es_lo_que_falta_de_la_ventana_hacia_arriba() {
		assertThat(SaveWindow.next(INICIO, 60, INICIO).retryAfterSeconds()).isEqualTo(3600);
		assertThat(SaveWindow.next(INICIO, 60, INICIO.plusSeconds(3599)).retryAfterSeconds()).isEqualTo(1);
		assertThat(SaveWindow.next(INICIO, 60, INICIO.plusSeconds(3599).plusMillis(500)).retryAfterSeconds())
				.isEqualTo(1);
		assertThat(SaveWindow.next(INICIO, 60, INICIO.plusMillis(1)).retryAfterSeconds()).isEqualTo(3600);
	}

	@Test
	void a_la_hora_justa_empieza_otra_ventana() {
		Instant unaHoraDespues = INICIO.plusSeconds(3600);

		assertThat(SaveWindow.next(INICIO, 60, unaHoraDespues.minusNanos(1)).allowed()).isFalse();
		assertThat(SaveWindow.next(INICIO, 60, unaHoraDespues)).isEqualTo(new Decision(true, unaHoraDespues, 1, 0));
	}

	/** Si el reloj retrocede no se regala otra ventana: sigue la anotada. */
	@Test
	void una_hora_anterior_al_inicio_de_la_ventana_no_la_reinicia() {
		assertThat(SaveWindow.next(INICIO, 60, INICIO.minusSeconds(10)))
				.isEqualTo(new Decision(false, INICIO, 60, 3610));
	}
}
