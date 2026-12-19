package com.aulaquest.challenges.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.ClosedBy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El intento se cierra una sola vez, corregido o cancelado (criterios 13 y 16). */
class AttemptTest {

	private static final Instant AHORA = Instant.parse("2026-12-19T12:00:00Z");

	@Test
	void se_corrige_una_sola_vez() {
		Attempt intento = abierto(false);
		intento.grade(new BigDecimal("80"), true, 50, 200, false, ClosedBy.STUDENT, AHORA);
		assertThat(intento.status()).isEqualTo(AttemptStatus.GRADED);
		assertThat(intento.score()).isEqualByComparingTo("80.00");
		assertThat(intento.score().scale()).isEqualTo(2);
		assertThatThrownBy(() -> intento.grade(new BigDecimal("10"), false, 0, 0, false, ClosedBy.STUDENT, AHORA))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> intento.cancel(ClosedBy.EXPIRY, AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(intento.score()).isEqualByComparingTo("80");
	}

	@Test
	void se_cancela_una_sola_vez_y_sin_nota() {
		Attempt intento = abierto(true);
		intento.cancel(ClosedBy.EXPIRY, AHORA);
		assertThat(intento.status()).isEqualTo(AttemptStatus.CANCELLED);
		assertThat(intento.score()).isNull();
		assertThatThrownBy(() -> intento.grade(new BigDecimal("80"), true, 0, 0, false, ClosedBy.STUDENT, AHORA))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void una_nota_fuera_de_rango_o_un_premio_desaprobado_son_errores_de_programacion() {
		assertThatThrownBy(() -> abierto(false).grade(new BigDecimal("100.01"), true, 0, 0, false, ClosedBy.STUDENT, AHORA))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> abierto(false).grade(new BigDecimal("50.001"), true, 0, 0, false, ClosedBy.STUDENT, AHORA))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> abierto(false).grade(new BigDecimal("40"), false, 10, 0, false, ClosedBy.STUDENT, AHORA))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> abierto(false).grade(new BigDecimal("40"), false, 0, 0, true, ClosedBy.STUDENT, AHORA))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void vence_desde_su_hora() {
		Attempt intento = new Attempt(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1,
				false, AHORA, AHORA.plusSeconds(60), 0, 0, false);
		assertThat(intento.isExpiredAt(AHORA.plusSeconds(59))).isFalse();
		assertThat(intento.isExpiredAt(AHORA.plusSeconds(60))).isTrue();
		intento.grade(BigDecimal.ZERO, false, 0, 0, false, ClosedBy.EXPIRY, AHORA.plusSeconds(60));
		assertThat(intento.isExpiredAt(AHORA.plusSeconds(120))).isFalse();
	}

	@Test
	void un_resultado_aprobado_no_vuelve_atras() {
		Result resultado = new Result(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), AHORA);
		resultado.settle(ChallengeResultStatus.PASSED, UUID.randomUUID(), new BigDecimal("70"), true, AHORA);
		Instant primera = resultado.firstPassedAt();
		resultado.settle(ChallengeResultStatus.PASSED, UUID.randomUUID(), new BigDecimal("90"), true, AHORA.plusSeconds(9));
		assertThat(resultado.firstPassedAt()).isEqualTo(primera);
		assertThatThrownBy(() -> resultado.settle(ChallengeResultStatus.FAILED, null, null, false, AHORA))
				.isInstanceOf(IllegalStateException.class);
	}

	private static Attempt abierto(boolean vida) {
		return new Attempt(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 3, vida, AHORA,
				null, 50, 250, false);
	}
}
