package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.OpenAttempt;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Un contenido por tipo: dos sin uno solo {@code @Primary} frenan el arranque; ninguno no. */
class ChallengeContentsTest {

	@Test
	void uno_por_tipo_vale_ese() {
		Contenido real = new Contenido();
		assertThat(ChallengeContents.resolve(List.of(new ChallengeContents.Candidate("real", real, false))))
				.containsEntry(ChallengeKind.THEORETICAL, real);
	}

	@Test
	void sin_ninguno_no_hay_contenido_para_el_tipo_y_la_app_arranca() {
		assertThat(ChallengeContents.resolve(List.of())).doesNotContainKey(ChallengeKind.THEORETICAL);
	}

	@Test
	void dos_del_mismo_tipo_frenan_el_arranque_salvo_uno_solo_primary() {
		Contenido real = new Contenido();
		Contenido prueba = new Contenido();
		assertThatThrownBy(() -> ChallengeContents.resolve(List.of(new ChallengeContents.Candidate("a", real, false),
				new ChallengeContents.Candidate("b", prueba, false)))).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("[a, b]");
		assertThatThrownBy(() -> ChallengeContents.resolve(List.of(new ChallengeContents.Candidate("a", real, true),
				new ChallengeContents.Candidate("b", prueba, true)))).isInstanceOf(IllegalStateException.class);
		assertThat(ChallengeContents.resolve(List.of(new ChallengeContents.Candidate("a", real, false),
				new ChallengeContents.Candidate("b", prueba, true)))).containsEntry(ChallengeKind.THEORETICAL, prueba);
	}

	private static final class Contenido implements ChallengeContent {

		@Override
		public ChallengeKind kind() {
			return ChallengeKind.THEORETICAL;
		}

		@Override
		public Optional<String> notReadyReason(UUID challengeId) {
			return Optional.empty();
		}

		@Override
		public void freeze(UUID challengeId) {
		}

		@Override
		public void prepare(OpenAttempt attempt) {
		}

		@Override
		public BigDecimal grade(UUID attemptId) {
			return BigDecimal.ZERO;
		}
	}
}
