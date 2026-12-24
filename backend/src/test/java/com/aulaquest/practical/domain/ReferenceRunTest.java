package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.practical.domain.rules.ContentVersion;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La prueba de la solución. */
class ReferenceRunTest {

	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");
	private static final ContentVersion VERSION = new ContentVersion("a".repeat(40), "b".repeat(40), "c".repeat(64));

	@Test
	void nace_en_cola_con_su_primer_trabajo_por_encolar() {
		ReferenceRun prueba = ReferenceRun.publish(UUID.randomUUID(), VERSION, UUID.randomUUID(), AHORA);

		assertThat(prueba.status()).isEqualTo(ReferenceRunStatus.QUEUED);
		assertThat(prueba.requestKey()).isEqualTo("ref:" + prueba.id() + ":r1:j1");
		assertThat(prueba.nextJobAt()).isEqualTo(AHORA);
		assertThat(prueba.version()).isEqualTo(VERSION);
		assertThat(ReferenceRun.control(UUID.randomUUID(), VERSION, null, AHORA.plusSeconds(600), AHORA).nextJobAt())
				.isEqualTo(AHORA.plusSeconds(600));
		assertThatThrownBy(() -> ReferenceRun.publish(UUID.randomUUID(), VERSION, null, AHORA))
				.isInstanceOf(NullPointerException.class);
	}
}
