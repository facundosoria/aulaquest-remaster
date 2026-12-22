package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El espacio de trabajo: PENDING, PROVISIONING, READY. */
class WorkspaceTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");
	private static final String SHA = "a".repeat(40);
	private static final UUID INTENTO = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

	private final Workspace espacio = new Workspace(INTENTO, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
			"escuela-demo", AHORA);

	@Test
	void nace_pendiente_con_el_repositorio_del_intento_y_sin_commit() {
		assertThat(espacio.status()).isEqualTo(WorkspaceStatus.PENDING);
		assertThat(espacio.repoName()).isEqualTo("aq-" + INTENTO);
		assertThat(espacio.headSha()).isNull();
	}

	@Test
	void pasa_por_provisioning_hasta_listo() {
		espacio.startProvisioning(AHORA.plusSeconds(1));
		assertThat(espacio.status()).isEqualTo(WorkspaceStatus.PROVISIONING);
		assertThat(espacio.provisioningStartedAt()).isEqualTo(AHORA.plusSeconds(1));

		espacio.ready(SHA, AHORA.plusSeconds(2));
		assertThat(espacio.status()).isEqualTo(WorkspaceStatus.READY);
		assertThat(espacio.headSha()).isEqualTo(SHA);

		espacio.advance("b".repeat(40), AHORA.plusSeconds(3));
		assertThat(espacio.headSha()).isEqualTo("b".repeat(40));
	}

	@Test
	void no_se_saltea_ni_se_repite_un_estado() {
		assertNoSePuede(() -> espacio.ready(SHA, AHORA));
		assertNoSePuede(() -> espacio.advance(SHA, AHORA));
		assertNoSePuede(() -> espacio.registerSave(AHORA));
		espacio.startProvisioning(AHORA);
		assertNoSePuede(() -> espacio.startProvisioning(AHORA));
		assertNoSePuede(() -> espacio.advance(SHA, AHORA));
		espacio.ready(SHA, AHORA);
		assertNoSePuede(() -> espacio.ready(SHA, AHORA));
		assertNoSePuede(() -> espacio.startProvisioning(AHORA));
	}

	@Test
	void el_commit_tiene_la_forma_de_un_commit() {
		espacio.startProvisioning(AHORA);

		assertThatThrownBy(() -> espacio.ready("main", AHORA)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void anota_los_guardados_del_cupo_y_el_rechazado_no_cuenta() {
		espacio.startProvisioning(AHORA);
		espacio.ready(SHA, AHORA);
		for (int i = 0; i < 60; i++) {
			assertThat(espacio.registerSave(AHORA.plusSeconds(i)).allowed()).isTrue();
		}

		assertThat(espacio.registerSave(AHORA.plusSeconds(60)).allowed()).isFalse();
		assertThat(espacio.saveCount()).isEqualTo(60);
		assertThat(espacio.registerSave(AHORA.plusSeconds(3600)).allowed()).isTrue();
		assertThat(espacio.saveCount()).isEqualTo(1);
	}

	private static void assertNoSePuede(Runnable accion) {
		assertThatThrownBy(accion::run).isInstanceOf(IllegalStateException.class);
	}
}
