package com.aulaquest.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AttemptCounterTest {

	private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

	@Test
	void cinco_intentos_de_entrar_pasan_y_el_sexto_bloquea_treinta_segundos() {
		AttemptCounter counter = counterOf(AttemptLimit.LOGIN);

		for (int i = 0; i < 5; i++) {
			assertThat(counter.register(NOW.plusSeconds(i))).isEmpty();
		}

		assertThat(counter.register(NOW.plusSeconds(5))).contains(NOW.plusSeconds(35));
	}

	@Test
	void mientras_dura_el_bloqueo_todo_intento_se_frena_y_el_bloqueo_no_se_alarga() {
		AttemptCounter counter = counterOf(AttemptLimit.LOGIN);
		Instant lockedUntil = lock(counter, NOW);

		assertThat(counter.register(NOW.plusSeconds(10))).contains(lockedUntil);
		assertThat(counter.register(NOW.plusSeconds(29))).contains(lockedUntil);
	}

	@Test
	void pasado_el_bloqueo_hay_cinco_intentos_mas_y_el_bloqueo_siguiente_dura_el_doble() {
		AttemptCounter counter = counterOf(AttemptLimit.LOGIN);
		Instant after = lock(counter, NOW);

		for (int i = 0; i < 5; i++) {
			assertThat(counter.register(after.plusSeconds(i))).isEmpty();
		}

		assertThat(counter.register(after.plusSeconds(5))).contains(after.plusSeconds(5 + 60));
	}

	@ParameterizedTest
	@CsvSource({"1, 30", "2, 60", "3, 120", "4, 240", "5, 480", "6, 900", "7, 900", "40, 900"})
	void cada_bloqueo_dura_el_doble_que_el_anterior_hasta_quince_minutos(int strikes, long seconds) {
		assertThat(AttemptCounter.lockFor(strikes)).isEqualTo(Duration.ofSeconds(seconds));
	}

	@Test
	void un_dia_sin_bloqueos_y_el_siguiente_vuelve_a_ser_el_primero() {
		AttemptCounter counter = counterOf(AttemptLimit.LOGIN);
		Instant first = lock(counter, NOW);
		Instant second = lock(counter, first);
		assertThat(Duration.between(first, second)).isEqualTo(Duration.ofSeconds(60));

		// Las 24 horas corren desde el último bloqueo, no desde el primero.
		Instant almostADay = first.plus(Duration.ofHours(24)).minusSeconds(1);
		Instant third = lock(counter, almostADay);
		assertThat(Duration.between(almostADay, third)).isEqualTo(Duration.ofSeconds(120));

		Instant aDayLater = almostADay.plus(Duration.ofHours(24));
		Instant fourth = lock(counter, aDayLater);
		assertThat(Duration.between(aDayLater, fourth)).isEqualTo(Duration.ofSeconds(30));
	}

	@Test
	void los_intentos_de_hace_mas_de_quince_minutos_no_cuentan() {
		AttemptCounter counter = counterOf(AttemptLimit.LOGIN);
		for (int i = 0; i < 5; i++) {
			counter.register(NOW);
		}

		assertThat(counter.register(NOW.plus(Duration.ofMinutes(15)))).isEmpty();
	}

	@Test
	void entrar_bien_borra_los_intentos_y_los_bloqueos() {
		AttemptCounter counter = counterOf(AttemptLimit.LOGIN);
		Instant after = lock(counter, NOW);
		counter.register(after);

		counter.clear(after);

		Instant again = lock(counter, after);
		assertThat(Duration.between(after, again)).isEqualTo(Duration.ofSeconds(30));
	}

	/** Pedir códigos o enlaces no es adivinar una clave: es un cupo, y el que se pasa espera la ventana. */
	@Test
	void un_cupo_simple_frena_hasta_que_termina_la_ventana() {
		AttemptCounter counter = counterOf(AttemptLimit.PASSWORD_RESET);
		for (int i = 0; i < 3; i++) {
			assertThat(counter.register(NOW.plusSeconds(i))).isEmpty();
		}
		Instant windowEnd = NOW.plus(Duration.ofMinutes(15));

		assertThat(counter.register(NOW.plusSeconds(60))).contains(windowEnd);
		assertThat(counter.register(windowEnd.minusSeconds(1))).contains(windowEnd);
		assertThat(counter.register(windowEnd)).isEmpty();
	}

	/** Agota los intentos a partir de {@code from} y devuelve hasta cuándo quedó bloqueado. */
	private static Instant lock(AttemptCounter counter, Instant from) {
		Optional<Instant> lockedUntil = Optional.empty();
		for (int i = 0; i < 6; i++) {
			lockedUntil = counter.register(from);
		}
		return lockedUntil.orElseThrow();
	}

	private static AttemptCounter counterOf(AttemptLimit limit) {
		return new AttemptCounter(UUID.randomUUID(), limit, "alguien@aulaquest.test", NOW);
	}
}
