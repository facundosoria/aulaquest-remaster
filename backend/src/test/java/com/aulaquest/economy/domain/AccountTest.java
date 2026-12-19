package com.aulaquest.economy.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

	private static final Instant AHORA = Instant.parse("2027-03-01T12:00:00Z");

	@Test
	void nace_abierta_con_cero_monedas_y_cero_vidas() {
		Account cuenta = nueva();
		assertThat(cuenta.isOpen()).isTrue();
		assertThat(cuenta.balance()).isEqualTo(new BigDecimal("0.00"));
		assertThat(cuenta.lives()).isZero();
		assertThat(cuenta.closedAt()).isNull();
	}

	@Test
	void acredita_y_debita_sin_quedar_negativa() {
		Account cuenta = nueva();
		assertThat(cuenta.moveCoins(new BigDecimal("100"), AHORA)).isEqualTo(new BigDecimal("100.00"));
		assertThat(cuenta.moveCoins(new BigDecimal("-100"), AHORA)).isEqualByComparingTo("0");
		assertThatThrownBy(() -> cuenta.moveCoins(new BigDecimal("-0.01"), AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(cuenta.balance()).isEqualByComparingTo("0");
	}

	@Test
	void no_pasa_el_maximo() {
		Account cuenta = nueva();
		cuenta.moveCoins(new BigDecimal("9999999999.99"), AHORA);
		assertThatThrownBy(() -> cuenta.moveCoins(new BigDecimal("0.01"), AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(cuenta.balance()).isEqualTo(new BigDecimal("9999999999.99"));
	}

	@Test
	void las_vidas_no_quedan_negativas() {
		Account cuenta = nueva();
		cuenta.moveLives(1, AHORA);
		assertThatThrownBy(() -> cuenta.moveLives(-2, AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(cuenta.moveLives(-1, AHORA)).isZero();
	}

	@Test
	void cerrada_por_retiro_no_admite_movimientos_y_se_reabre_con_lo_que_tenia() {
		Account cuenta = nueva();
		cuenta.moveCoins(new BigDecimal("40"), AHORA);
		cuenta.moveLives(3, AHORA);

		assertThat(cuenta.close(AccountStatus.UNENROLLED, AHORA)).isTrue();
		assertThat(cuenta.closedAt()).isEqualTo(AHORA);
		assertThatThrownBy(() -> cuenta.moveCoins(BigDecimal.ONE, AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> cuenta.moveLives(1, AHORA)).isInstanceOf(IllegalStateException.class);

		UUID otraInscripcion = UUID.randomUUID();
		assertThat(cuenta.reopen(otraInscripcion, AHORA)).isTrue();
		assertThat(cuenta.isOpen()).isTrue();
		assertThat(cuenta.closedAt()).isNull();
		assertThat(cuenta.balance()).isEqualByComparingTo("40");
		assertThat(cuenta.lives()).isEqualTo(3);
		assertThat(cuenta.enrollmentId()).isEqualTo(otraInscripcion);
	}

	@Test
	void archivada_no_se_reabre_nunca_aunque_estuviera_retirada() {
		Account abierta = nueva();
		assertThat(abierta.close(AccountStatus.ARCHIVED, AHORA)).isTrue();
		assertThat(abierta.reopen(null, AHORA)).isFalse();
		assertThat(abierta.close(AccountStatus.UNENROLLED, AHORA)).isFalse();
		assertThat(abierta.status()).isEqualTo(AccountStatus.ARCHIVED);

		Account retirada = nueva();
		retirada.close(AccountStatus.UNENROLLED, AHORA);
		assertThat(retirada.close(AccountStatus.ARCHIVED, AHORA.plusSeconds(60))).isTrue();
		assertThat(retirada.closedAt()).isEqualTo(AHORA);
		assertThat(retirada.reopen(null, AHORA)).isFalse();
	}

	@Test
	void cerrar_dos_veces_o_reabrir_una_abierta_no_cambia_nada() {
		Account cuenta = nueva();
		assertThat(cuenta.reopen(null, AHORA)).isFalse();
		cuenta.close(AccountStatus.UNENROLLED, AHORA);
		assertThat(cuenta.close(AccountStatus.UNENROLLED, AHORA.plusSeconds(1))).isFalse();
		assertThat(cuenta.closedAt()).isEqualTo(AHORA);
		assertThatThrownBy(() -> cuenta.close(AccountStatus.OPEN, AHORA)).isInstanceOf(IllegalArgumentException.class);
	}

	private static Account nueva() {
		return new Account(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), AHORA);
	}
}
