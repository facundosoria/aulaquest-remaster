package com.aulaquest.grading.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.grading.domain.rules.Lease;
import com.aulaquest.grading.spi.GradingProfile;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La entrada se toma con un lease, vence una vez y vuelve, la segunda se cierra; al cerrarse recuerda su lease. */
class QueueEntryTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");

	@Test
	void se_toma_con_un_lease_que_vale_hasta_su_vencimiento() {
		QueueEntry entrada = nueva();
		Lease lease = Lease.issue(AHORA, 60);

		assertThat(entrada.take(lease, "worker-1")).isEqualTo(1);

		assertThat(entrada.status()).isEqualTo(EntryStatus.RUNNING);
		assertThat(entrada.holdsActiveLease(lease.hash(), AHORA.plusSeconds(209))).isTrue();
		assertThat(entrada.holdsActiveLease(lease.hash(), AHORA.plusSeconds(210))).isFalse();
		assertThat(entrada.holdsActiveLease(Lease.issue(AHORA, 60).hash(), AHORA)).isFalse();
		assertThat(entrada.isExpired(AHORA.plusSeconds(209))).isFalse();
		assertThat(entrada.isExpired(AHORA.plusSeconds(210))).isTrue();
	}

	@Test
	void no_se_toma_dos_veces_seguidas() {
		QueueEntry entrada = nueva();
		entrada.take(Lease.issue(AHORA, 60), "worker-1");

		assertThatThrownBy(() -> entrada.take(Lease.issue(AHORA, 60), "worker-2"))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void vencida_la_primera_vez_vuelve_a_la_cola_sin_lease_y_la_segunda_se_cierra() {
		QueueEntry entrada = nueva();
		Lease primero = Lease.issue(AHORA, 60);
		entrada.take(primero, "worker-1");

		assertThat(entrada.expire(primero.expiresAt())).isTrue();
		assertThat(entrada.status()).isEqualTo(EntryStatus.QUEUED);
		assertThat(entrada.holdsActiveLease(primero.hash(), AHORA)).isFalse();
		assertThat(entrada.closedWithLease(primero.hash())).isFalse();
		assertThat(entrada.workerId()).isNull();

		Lease segundo = Lease.issue(AHORA.plusSeconds(300), 60);
		assertThat(entrada.take(segundo, "worker-2")).isEqualTo(2);
		assertThat(entrada.expire(segundo.expiresAt())).isFalse();

		assertThat(entrada.status()).isEqualTo(EntryStatus.CLOSED);
		assertThat(entrada.closedWithLease(segundo.hash())).isFalse();
		assertThatThrownBy(() -> entrada.take(Lease.issue(AHORA, 60), "worker-3")).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void no_vence_antes_de_hora_ni_sin_tomar() {
		QueueEntry entrada = nueva();
		assertThatThrownBy(() -> entrada.expire(AHORA.plusSeconds(1_000))).isInstanceOf(IllegalStateException.class);

		Lease lease = Lease.issue(AHORA, 60);
		entrada.take(lease, "worker-1");
		assertThatThrownBy(() -> entrada.expire(lease.expiresAt().minusMillis(1)))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void cerrada_por_un_resultado_recuerda_el_lease_y_no_vence() {
		QueueEntry entrada = nueva();
		Lease lease = Lease.issue(AHORA, 60);
		entrada.take(lease, "worker-1");

		entrada.close(AHORA.plusSeconds(30));

		assertThat(entrada.status()).isEqualTo(EntryStatus.CLOSED);
		assertThat(entrada.closedWithLease(lease.hash())).isTrue();
		assertThat(entrada.closedWithLease(Lease.issue(AHORA, 60).hash())).isFalse();
		assertThat(entrada.holdsActiveLease(lease.hash(), AHORA)).isFalse();
		assertThat(entrada.isExpired(AHORA.plusSeconds(10_000))).isFalse();
		assertThatThrownBy(() -> entrada.close(AHORA)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void una_entrada_nueva_se_inserta_siempre() {
		assertThat(nueva().isNew()).isTrue();
	}

	private static QueueEntry nueva() {
		return new QueueEntry(UUID.randomUUID(), UUID.randomUUID(), null, GradingProfile.NODE22_VITEST, AHORA);
	}
}
