package com.aulaquest.theoretical.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CompositionTest {

	private static final Instant AHORA = Instant.parse("2026-12-19T12:00:00Z");
	private static final UUID DOCENTE = UUID.randomUUID();

	@Test
	void se_rearma_hasta_que_se_congela() {
		Composition composicion = new Composition(UUID.randomUUID(), UUID.randomUUID(), false, DOCENTE, AHORA);
		composicion.replace(true, DOCENTE, AHORA.plusSeconds(1));
		assertThat(composicion.shuffleQuestions()).isTrue();

		composicion.freeze(AHORA.plusSeconds(2));
		composicion.freeze(AHORA.plusSeconds(3));
		assertThat(composicion.frozenAt()).isEqualTo(AHORA.plusSeconds(2));
	}

	@Test
	void congelada_no_cambia() {
		Composition composicion = new Composition(UUID.randomUUID(), UUID.randomUUID(), false, DOCENTE, AHORA);
		composicion.freeze(AHORA);

		assertThatThrownBy(() -> composicion.replace(true, DOCENTE, AHORA.plusSeconds(1)))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
		assertThat(composicion.shuffleQuestions()).isFalse();
		assertThat(composicion.updatedAt()).isEqualTo(AHORA);
	}
}
