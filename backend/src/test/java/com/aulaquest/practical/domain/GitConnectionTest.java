package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La conexión y su flujo: un solo uso y 15 minutos. */
class GitConnectionTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");
	private static final String HASH = "c".repeat(64);

	@Test
	void desconectar_la_apaga_y_volver_a_conectar_la_prende() {
		GitConnection conexion = new GitConnection("Escuela-Demo", 42, UUID.randomUUID(), AHORA);
		assertThat(conexion.isAccount("escuela-demo")).isTrue();
		assertThat(conexion.isAccount("otra")).isFalse();

		conexion.disable(AHORA.plusSeconds(1));
		conexion.disable(AHORA.plusSeconds(2));
		assertThat(conexion.isActive()).isFalse();
		assertThat(conexion.updatedAt()).isEqualTo(AHORA.plusSeconds(1));

		conexion.connect("Escuela-Demo", 43, UUID.randomUUID(), AHORA.plusSeconds(3));
		assertThat(conexion.isActive()).isTrue();
		assertThat(conexion.installationId()).isEqualTo(43);
	}

	@Test
	void el_flujo_vale_15_minutos_y_a_la_hora_justa_ya_no() {
		GitInstallFlow flujo = flujo();

		assertThat(flujo.expiresAt()).isEqualTo(AHORA.plusSeconds(900));
		assertThat(flujo.isUsable(AHORA.plusSeconds(899))).isTrue();
		assertThat(flujo.isUsable(AHORA.plusSeconds(900))).isFalse();
		assertThatThrownBy(() -> flujo.consume(AHORA.plusSeconds(900))).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void el_flujo_sirve_una_sola_vez_y_anulado_no_sirve() {
		GitInstallFlow usado = flujo();
		usado.consume(AHORA);
		assertThat(usado.isUsable(AHORA)).isFalse();
		assertThatThrownBy(() -> usado.consume(AHORA)).isInstanceOf(IllegalStateException.class);

		GitInstallFlow anulado = flujo();
		anulado.annul(AHORA);
		anulado.annul(AHORA.plusSeconds(5));
		assertThat(anulado.consumedAt()).isEqualTo(AHORA);
		assertThatThrownBy(() -> anulado.consume(AHORA)).isInstanceOf(IllegalStateException.class);
	}

	private static GitInstallFlow flujo() {
		return new GitInstallFlow(UUID.randomUUID(), HASH, UUID.randomUUID(), AHORA);
	}
}
