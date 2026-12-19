package com.aulaquest.theoretical.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.theoretical.domain.rules.Json;
import com.aulaquest.theoretical.domain.rules.QuestionShapes;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuestionTest {

	private static final Instant AHORA = Instant.parse("2026-12-19T12:00:00Z");
	private static final UUID DOCENTE = UUID.randomUUID();

	@Test
	void cada_edicion_es_la_version_siguiente_y_la_anterior_no_cambia() {
		Question pregunta = guardada();
		QuestionVersion v1 = pregunta.firstVersion(forma("¿Uno?", true), DOCENTE, AHORA);
		QuestionVersion v2 = pregunta.nextVersion(forma("¿Dos?", false), DOCENTE, AHORA.plusSeconds(60));

		assertThat(v1.number()).isEqualTo(1);
		assertThat(v2.number()).isEqualTo(2);
		assertThat(pregunta.currentVersion()).isEqualTo(2);
		assertThat(v1.statement()).isEqualTo("¿Uno?");
		assertThat(v1.answerKey().path("value").booleanValue()).isTrue();
		assertThat(v2.answerKey().path("value").booleanValue()).isFalse();
		assertThat(v2.type()).isEqualTo(QuestionType.TRUE_FALSE);
	}

	@Test
	void sin_guardar_no_tiene_version_y_borrada_no_se_edita_ni_se_borra_otra_vez() {
		Question nueva = new Question(UUID.randomUUID(), DOCENTE, QuestionType.TRUE_FALSE, AHORA);
		assertThatThrownBy(() -> nueva.firstVersion(forma("x", true), DOCENTE, AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> nueva.nextVersion(forma("x", true), DOCENTE, AHORA)).isInstanceOf(IllegalStateException.class);

		Question pregunta = guardada();
		pregunta.firstVersion(forma("x", true), DOCENTE, AHORA);
		pregunta.delete(AHORA);
		assertThat(pregunta.isDeleted()).isTrue();
		assertThatThrownBy(() -> pregunta.nextVersion(forma("y", true), DOCENTE, AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> pregunta.delete(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(pregunta.currentVersion()).isEqualTo(1);
	}

	@Test
	void la_version_1_es_solo_de_la_recien_guardada() {
		Question pregunta = guardada();
		assertThat(pregunta.currentVersion()).isEqualTo(1);
		pregunta.nextVersion(forma("x", true), DOCENTE, AHORA);
		assertThatThrownBy(() -> pregunta.firstVersion(forma("y", true), DOCENTE, AHORA))
				.isInstanceOf(IllegalStateException.class);
	}

	private static Question guardada() {
		Question pregunta = new Question(UUID.randomUUID(), DOCENTE, QuestionType.TRUE_FALSE, AHORA);
		ReflectionTestUtils.setField(pregunta, "id", UUID.randomUUID());
		return pregunta;
	}

	private static QuestionShapes.Shaped forma(String enunciado, boolean valor) {
		return QuestionShapes.question(QuestionType.TRUE_FALSE, enunciado, Json.parse("{}"),
				Json.parse("{\"value\":" + valor + "}"));
	}
}
