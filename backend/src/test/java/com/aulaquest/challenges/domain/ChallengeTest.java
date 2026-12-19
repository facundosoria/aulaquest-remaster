package com.aulaquest.challenges.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Las transiciones del desafío y que no se edite fuera de borrador (criterios 3 y 6). */
class ChallengeTest {

	private static final Instant AHORA = Instant.parse("2026-12-19T12:00:00Z");

	@Test
	void nace_en_borrador_y_se_edita() {
		Challenge desafio = borrador();
		desafio.edit("Otro", "texto", ChallengeSettings.defaults(Difficulty.ADVANCED), AHORA.plusSeconds(1));
		assertThat(desafio.status()).isEqualTo(ChallengeStatus.DRAFT);
		assertThat(desafio.title()).isEqualTo("Otro");
		assertThat(desafio.settings().difficulty()).isEqualTo(Difficulty.ADVANCED);
	}

	@Test
	void publicado_no_se_edita_y_nada_cambia() {
		Challenge desafio = borrador();
		desafio.publish(AHORA);
		assertThat(desafio.status()).isEqualTo(ChallengeStatus.PUBLISHED);
		assertThat(desafio.publishedAt()).isEqualTo(AHORA);
		conflicto(() -> desafio.edit("Otro", null, ChallengeSettings.defaults(Difficulty.BASIC), AHORA));
		assertThat(desafio.title()).isEqualTo("Desafío");
		assertThat(desafio.settings().difficulty()).isEqualTo(Difficulty.MEDIUM);
		conflicto(() -> desafio.publish(AHORA));
	}

	@Test
	void se_archiva_desde_borrador_o_publicado_y_no_vuelve() {
		Challenge desdeBorrador = borrador();
		desdeBorrador.archive(AHORA);
		assertThat(desdeBorrador.status()).isEqualTo(ChallengeStatus.ARCHIVED);
		conflicto(() -> desdeBorrador.publish(AHORA));
		conflicto(() -> desdeBorrador.archive(AHORA));

		Challenge publicado = borrador();
		publicado.publish(AHORA);
		publicado.archive(AHORA.plusSeconds(5));
		assertThat(publicado.archivedAt()).isEqualTo(AHORA.plusSeconds(5));
		conflicto(() -> publicado.edit("x", null, ChallengeSettings.defaults(Difficulty.BASIC), AHORA));
	}

	@Test
	void la_version_copia_la_configuracion() {
		Challenge desafio = borrador();
		ChallengeVersion version = new ChallengeVersion(UUID.randomUUID(), 1, desafio.settings(), AHORA);
		assertThat(version.settings()).isEqualTo(desafio.settings());
		assertThatThrownBy(() -> new ChallengeVersion(UUID.randomUUID(), 0, desafio.settings(), AHORA))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static Challenge borrador() {
		return new Challenge(UUID.randomUUID(), ChallengeKind.THEORETICAL, "Desafío", null,
				ChallengeSettings.defaults(Difficulty.MEDIUM), UUID.randomUUID(), AHORA);
	}

	private static void conflicto(Runnable accion) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
	}
}
