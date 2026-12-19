package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class LoginChallengeTest {

	private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");
	private static final String CODE = "048213";
	private static final KeyedHasher HASHER = KeyedHasher.derivedFrom("clave-de-los-tests-que-no-es-un-secreto");

	@Test
	void el_codigo_nuevo_tiene_seis_digitos() {
		for (int i = 0; i < 200; i++) {
			assertThat(LoginChallenge.newCode()).matches("\\d{6}");
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"048213", " 048213 ", "048 213", "048-213"})
	void el_codigo_se_acepta_con_los_espacios_o_guiones_que_haya_puesto_la_persona(String typed) {
		assertThat(LoginChallenge.tidy(typed)).contains(CODE);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "04821", "0482134", "o48213", "048.213"})
	void lo_que_no_son_seis_digitos_no_es_un_codigo(String typed) {
		assertThat(LoginChallenge.tidy(typed)).isEmpty();
	}

	@Test
	void el_codigo_correcto_sirve_una_sola_vez() {
		LoginChallenge challenge = challenge();

		assertThat(challenge.redeem(CODE, HASHER, NOW.plusSeconds(60))).isTrue();
		assertThat(challenge.redeem(CODE, HASHER, NOW.plusSeconds(61))).isFalse();
	}

	@Test
	void a_los_cinco_minutos_el_codigo_ya_no_sirve() {
		assertThat(challenge().redeem(CODE, HASHER, NOW.plusSeconds(299))).isTrue();
		assertThat(challenge().redeem(CODE, HASHER, NOW.plusSeconds(300))).isFalse();
	}

	@Test
	void con_cuatro_codigos_equivocados_todavia_entra_y_con_cinco_ya_no() {
		LoginChallenge conCuatro = challenge();
		LoginChallenge conCinco = challenge();
		for (int i = 0; i < 4; i++) {
			assertThat(conCuatro.redeem("111111", HASHER, NOW)).isFalse();
			assertThat(conCinco.redeem("111111", HASHER, NOW)).isFalse();
		}
		conCinco.redeem("111111", HASHER, NOW);

		assertThat(conCuatro.redeem(CODE, HASHER, NOW)).isTrue();
		assertThat(conCinco.redeem(CODE, HASHER, NOW)).isFalse();
		assertThat(conCinco.isOpen(NOW)).isFalse();
	}

	@Test
	void pedir_otro_codigo_anula_el_anterior_y_vuelve_a_dar_cinco_minutos() {
		LoginChallenge challenge = challenge();
		Instant later = NOW.plusSeconds(240);

		challenge.renew("777777", HASHER, later);

		assertThat(challenge.expiresAt()).isEqualTo(later.plus(LoginChallenge.CODE_TTL));
		assertThat(challenge.redeem(CODE, HASHER, later)).isFalse();
		assertThat(challenge.redeem("777777", HASHER, NOW.plusSeconds(400))).isTrue();
	}

	@Test
	void con_los_errores_de_la_cuenta_gastados_el_desafio_muere_aunque_le_queden_los_suyos() {
		LoginChallenge challenge = challenge();

		challenge.exhaust();

		assertThat(challenge.isOpen(NOW)).isFalse();
		assertThat(challenge.redeem(CODE, HASHER, NOW)).isFalse();
	}

	private static LoginChallenge challenge() {
		return new LoginChallenge(UUID.randomUUID(), UUID.randomUUID(), CODE, HASHER, NOW);
	}
}
