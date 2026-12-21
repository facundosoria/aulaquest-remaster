package com.aulaquest.grading.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.aulaquest.grading.domain.rules.RequestLimits;
import com.aulaquest.grading.domain.rules.ResultLimits;
import com.aulaquest.grading.domain.rules.ResultLimits.CheckedResult;
import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Un trabajo termina una sola vez: con el resultado del worker, rechazado por el monolito o como falla de infraestructura. */
class GradingJobTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");

	@Test
	void nace_en_cola_con_el_pedido_revisado() {
		GradingJob trabajo = nuevo();

		assertThat(trabajo.status()).isEqualTo(JobStatus.QUEUED);
		assertThat(trabajo.attempts()).isZero();
		assertThat(trabajo.timeoutSeconds()).isEqualTo(120);
		assertThat(trabajo.profile()).isEqualTo(GradingProfile.JAVA21_JUNIT);
		assertThat(trabajo.isFinished()).isFalse();
	}

	@Test
	void empieza_y_termina_con_el_resultado_del_worker() {
		GradingJob trabajo = nuevo();
		trabajo.start(1, AHORA);

		trabajo.finish(Outcome.COMPLETED, resultado("COMPLETED"), "worker-1", AHORA.plusSeconds(30));

		assertThat(trabajo.status()).isEqualTo(JobStatus.DONE);
		assertThat(trabajo.outcome()).isEqualTo(Outcome.COMPLETED);
		assertThat(trabajo.suites()).singleElement()
				.satisfies(s -> assertThat(s.earned()).isEqualByComparingTo("7.5"));
		assertThat(trabajo.finishedWith(resultado("COMPLETED").hash())).isTrue();
		assertThat(trabajo.finishedWith(resultado("TIMEOUT").hash())).isFalse();
		assertThat(trabajo.workerId()).isEqualTo("worker-1");
		assertThat(trabajo.finishedAt()).isEqualTo(AHORA.plusSeconds(30));
	}

	@Test
	void no_termina_dos_veces() {
		GradingJob trabajo = nuevo();
		trabajo.start(1, AHORA);
		trabajo.finish(Outcome.COMPLETED, resultado("COMPLETED"), "worker-1", AHORA);

		assertThatThrownBy(() -> trabajo.finish(Outcome.TIMEOUT, resultado("TIMEOUT"), "worker-2", AHORA))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> trabajo.reject(GradingJob.SOURCE_TOO_LARGE, AHORA))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> trabajo.failInfrastructure(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(trabajo::requeue).isInstanceOf(IllegalStateException.class);
		assertThat(trabajo.outcome()).isEqualTo(Outcome.COMPLETED);
	}

	@Test
	void rechazado_por_el_monolito_queda_done_sin_hash_y_no_acepta_resultado() {
		GradingJob trabajo = nuevo();
		trabajo.start(1, AHORA);

		trabajo.reject(GradingJob.SOURCE_TOO_LARGE, AHORA);

		assertThat(trabajo.status()).isEqualTo(JobStatus.DONE);
		assertThat(trabajo.outcome()).isEqualTo(Outcome.REJECTED);
		assertThat(trabajo.reason()).isEqualTo("SOURCE_TOO_LARGE");
		assertThat(trabajo.suites()).isEmpty();
		assertThat(trabajo.finishedWith(resultado("COMPLETED").hash())).isFalse();
		assertThatThrownBy(() -> trabajo.finish(Outcome.COMPLETED, resultado("COMPLETED"), "w", AHORA))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void vuelve_a_la_cola_una_vez_y_la_segunda_falla_por_infraestructura() {
		GradingJob trabajo = nuevo();
		trabajo.start(1, AHORA);
		trabajo.requeue();
		assertThat(trabajo.status()).isEqualTo(JobStatus.QUEUED);
		assertThat(trabajo.startedAt()).isNull();

		trabajo.start(2, AHORA.plusSeconds(300));
		trabajo.failInfrastructure(AHORA.plusSeconds(600));

		assertThat(trabajo.status()).isEqualTo(JobStatus.INFRA_FAILED);
		assertThat(trabajo.attempts()).isEqualTo(2);
		assertThat(trabajo.outcome()).isNull();
		assertThat(trabajo.isFinished()).isTrue();
	}

	@Test
	void no_se_toma_una_tercera_vez_ni_salteando_una() {
		GradingJob trabajo = nuevo();
		assertThatThrownBy(() -> trabajo.start(2, AHORA)).isInstanceOf(IllegalStateException.class);
		trabajo.start(1, AHORA);
		assertThatThrownBy(() -> trabajo.start(2, AHORA)).isInstanceOf(IllegalStateException.class);
		trabajo.requeue();
		trabajo.start(2, AHORA);
		trabajo.requeue();
		assertThatThrownBy(() -> trabajo.start(3, AHORA)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void sin_tomar_no_termina() {
		GradingJob trabajo = nuevo();

		assertThatThrownBy(() -> trabajo.finish(Outcome.COMPLETED, resultado("COMPLETED"), "w", AHORA))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> trabajo.failInfrastructure(AHORA)).isInstanceOf(IllegalStateException.class);
	}

	private static GradingJob nuevo() {
		return new GradingJob(RequestLimits.check("prueba", "clave", null, GradingProfile.JAVA21_JUNIT, null, null,
				"codigo", "pruebas", "{}"), AHORA);
	}

	private static CheckedResult resultado(String outcome) {
		return ResultLimits.check(outcome, false, null,
				List.of(new ResultLimits.SuiteInput("basicos", new BigDecimal("7.5"), BigDecimal.TEN, 3, 4)),
				"salida", null, 10L);
	}
}
