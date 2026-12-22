package com.aulaquest.practical.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.practical.domain.rules.Score;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La entrega: en cola, con sus trabajos, y cerrada una sola vez. */
class SubmissionTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");
	private static final String SHA = "a".repeat(40);
	private static final UUID INTENTO = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
	private static final Score.Graded NOTA = new Score.Graded(new BigDecimal("85.00"),
			List.of(new Score.SuitePoints("basicos", 30, new BigDecimal("15.00"))));

	private final Submission entrega = enCola(1);

	@Test
	void nace_en_cola_con_la_clave_de_su_primer_trabajo() {
		assertThat(entrega.status()).isEqualTo(SubmissionStatus.QUEUED);
		assertThat(entrega.requestKey()).isEqualTo("att:" + INTENTO + ":s1:j1");
		assertThat(entrega.jobCount()).isEqualTo(1);
		assertThat(entrega.score()).isNull();
	}

	@Test
	void tiene_hasta_3_trabajos() {
		assertThat(entrega.nextJob(AHORA).format()).isEqualTo("att:" + INTENTO + ":s1:j2");
		assertThat(entrega.canRetry()).isTrue();
		entrega.nextJob(AHORA);

		assertThat(entrega.canRetry()).isFalse();
		assertThat(entrega.requestKey()).endsWith(":j3");
		assertThatThrownBy(() -> entrega.nextJob(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(entrega.jobCount()).isEqualTo(3);
	}

	@Test
	void con_nota_queda_cerrada_y_no_se_cierra_otra_vez() {
		entrega.grade(NOTA, Outcome.COMPLETED, null, AHORA);

		assertThat(entrega.status()).isEqualTo(SubmissionStatus.GRADED);
		assertThat(entrega.score()).isEqualTo(new BigDecimal("85.00"));
		assertThat(entrega.suitePoints()).isEqualTo(NOTA.suites());
		assertThat(entrega.gradedAt()).isEqualTo(AHORA);
		assertCerrada(entrega);
		assertThat(entrega.score()).isEqualTo(new BigDecimal("85.00"));
	}

	@Test
	void fallida_queda_cerrada() {
		entrega.fail(AHORA);

		assertThat(entrega.status()).isEqualTo(SubmissionStatus.FAILED);
		assertThat(entrega.score()).isNull();
		assertCerrada(entrega);
	}

	@Test
	void sin_nada_entregado_nace_con_0_y_cerrada() {
		Submission vacia = Submission.nothingDelivered(INTENTO, UUID.randomUUID(), UUID.randomUUID(), 1,
				ClosedBy.EXPIRY, AHORA);

		assertThat(vacia.status()).isEqualTo(SubmissionStatus.GRADED);
		assertThat(vacia.score()).isEqualTo(new BigDecimal("0.00"));
		assertThat(vacia.reason()).isEqualTo("NOTHING_DELIVERED");
		assertThat(vacia.commitSha()).isNull();
		assertThat(vacia.requestKey()).isNull();
		assertThat(vacia.jobCount()).isZero();
		assertCerrada(vacia);
	}

	@Test
	void el_numero_va_de_1_a_5_y_el_commit_es_un_commit() {
		assertThat(enCola(5).number()).isEqualTo(5);
		assertThatThrownBy(() -> enCola(6)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Submission.nothingDelivered(INTENTO, UUID.randomUUID(), UUID.randomUUID(), 0,
				ClosedBy.STUDENT, AHORA)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Submission.queued(INTENTO, UUID.randomUUID(), UUID.randomUUID(), 1, "main",
				ClosedBy.STUDENT, AHORA)).isInstanceOf(IllegalArgumentException.class);
	}

	private static void assertCerrada(Submission entrega) {
		assertThatThrownBy(() -> entrega.grade(NOTA, Outcome.COMPLETED, null, AHORA))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> entrega.fail(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> entrega.nextJob(AHORA)).isInstanceOf(IllegalStateException.class);
	}

	private static Submission enCola(int numero) {
		return Submission.queued(INTENTO, UUID.randomUUID(), UUID.randomUUID(), numero, SHA, ClosedBy.STUDENT, AHORA);
	}
}
