package com.aulaquest.chat.domain.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 8 en su parte pura: diez mensajes cada cinco segundos. */
class SendLimitTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:10Z");

	private static List<Instant> hace(long... milisegundos) {
		return java.util.Arrays.stream(milisegundos).mapToObj(ms -> AHORA.minusMillis(ms)).toList();
	}

	@Test
	void con_nueve_en_la_ventana_pasa_el_decimo() {
		List<Instant> nueve = IntStream.range(0, 9).mapToObj(i -> AHORA.minusMillis(100L * i)).toList();

		SendLimit.Verdict veredicto = SendLimit.check(nueve, AHORA);

		assertThat(veredicto.allowed()).isTrue();
		assertThat(veredicto.retryAfterSeconds()).isZero();
	}

	@Test
	void con_diez_en_la_ventana_el_once_no_pasa_y_dice_cuanto_falta() {
		// El décimo más reciente es el más viejo de los diez: salió hace 3 s, falta 2 s.
		List<Instant> diez = IntStream.range(0, 10).mapToObj(i -> AHORA.minusMillis(3_000L - 100L * i)).toList();

		SendLimit.Verdict veredicto = SendLimit.check(diez, AHORA);

		assertThat(veredicto.allowed()).isFalse();
		assertThat(veredicto.retryAfter()).isEqualTo(Duration.ofSeconds(2));
		assertThat(veredicto.retryAfterSeconds()).isEqualTo(2);
	}

	@Test
	void un_mensaje_de_hace_exactamente_cinco_segundos_ya_no_cuenta() {
		List<Instant> envios = hace(5_000, 4_000, 3_900, 3_800, 3_700, 3_600, 3_500, 3_400, 3_300, 3_200);

		assertThat(SendLimit.check(envios, AHORA).allowed()).isTrue();
		assertThat(SendLimit.check(hace(4_999, 4_000, 3_900, 3_800, 3_700, 3_600, 3_500, 3_400, 3_300, 3_200), AHORA)
				.allowed()).isFalse();
	}

	@Test
	void los_de_antes_de_la_ventana_se_ignoran_aunque_sean_muchos() {
		List<Instant> viejos = IntStream.range(0, 50).mapToObj(i -> AHORA.minusSeconds(6 + i)).toList();

		assertThat(SendLimit.check(viejos, AHORA).allowed()).isTrue();
	}

	@Test
	void con_mas_de_diez_falta_hasta_que_salga_el_decimo_mas_reciente() {
		// Doce envíos: el décimo más reciente es el de hace 1,1 s; falta 3,9 s, que se avisa como 4.
		List<Instant> doce = IntStream.range(0, 12).mapToObj(i -> AHORA.minusMillis(200L + 100L * i)).toList();

		SendLimit.Verdict veredicto = SendLimit.check(doce, AHORA);

		assertThat(veredicto.allowed()).isFalse();
		assertThat(veredicto.retryAfter()).isEqualTo(Duration.ofMillis(3_900));
		assertThat(veredicto.retryAfterSeconds()).isEqualTo(4);
	}

	@Test
	void el_reintento_es_de_un_segundo_como_minimo() {
		List<Instant> diez = IntStream.range(0, 10).mapToObj(i -> AHORA.minusMillis(4_999)).toList();

		assertThat(SendLimit.check(diez, AHORA).retryAfterSeconds()).isEqualTo(1);
	}
}
