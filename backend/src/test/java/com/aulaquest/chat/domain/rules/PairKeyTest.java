package com.aulaquest.chat.domain.rules;

import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Criterio 11 en su parte pura: el par ordenado de un directo. */
class PairKeyTest {

	private static final UUID BAJO = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID ALTO = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");

	@Test
	void el_par_es_el_mismo_en_cualquier_orden() {
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();

		assertThat(PairKey.of(a, b)).isEqualTo(PairKey.of(b, a));
		assertThat(PairKey.of(a, b).low()).isNotEqualTo(PairKey.of(a, b).high());
	}

	@Test
	void el_menor_va_primero_como_ordena_postgresql() {
		// Con signo, ffff… es menor que 0000…; PostgreSQL ordena los 16 bytes sin signo y el CHECK de la tabla lo usa.
		assertThat(ALTO.compareTo(BAJO)).isNegative();

		PairKey par = PairKey.of(ALTO, BAJO);

		assertThat(par.low()).isEqualTo(BAJO);
		assertThat(par.high()).isEqualTo(ALTO);
	}

	@Test
	void ordena_por_el_segundo_bloque_cuando_el_primero_es_igual() {
		UUID uno = UUID.fromString("11111111-1111-1111-1111-000000000001");
		UUID dos = UUID.fromString("11111111-1111-1111-1111-800000000000");

		assertThat(PairKey.of(dos, uno).low()).isEqualTo(uno);
	}

	@Test
	void la_misma_cuenta_dos_veces_es_400() {
		UUID a = UUID.randomUUID();

		assertThatThrownBy(() -> PairKey.of(a, a)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}

	@Test
	void falta_una_cuenta_es_400() {
		assertThatThrownBy(() -> PairKey.of(null, BAJO)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
		assertThatThrownBy(() -> PairKey.of(BAJO, null)).isInstanceOf(ProblemException.class);
	}

	@Test
	void sabe_quien_es_de_el_y_quien_es_el_otro() {
		UUID ajena = UUID.randomUUID();
		PairKey par = PairKey.of(ALTO, BAJO);

		assertThat(par.includes(ALTO)).isTrue();
		assertThat(par.includes(BAJO)).isTrue();
		assertThat(par.includes(ajena)).isFalse();
		assertThat(par.otherThan(ALTO)).isEqualTo(BAJO);
		assertThat(par.otherThan(BAJO)).isEqualTo(ALTO);
		assertThat(par.otherThan(ajena)).isNull();
	}

	@Test
	void un_par_desordenado_o_repetido_no_se_construye() {
		assertThatThrownBy(() -> new PairKey(ALTO, BAJO)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PairKey(BAJO, BAJO)).isInstanceOf(IllegalArgumentException.class);
	}
}
