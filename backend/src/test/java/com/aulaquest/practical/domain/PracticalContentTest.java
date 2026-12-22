package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.practical.domain.rules.ContentRules.CheckedContent;
import com.aulaquest.practical.domain.rules.PlanSuite;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El contenido: verificar, perder la verificación al cambiar y quedar congelado. */
class PracticalContentTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");
	private static final String MAIN = "a".repeat(40);
	private static final String TESTS = "b".repeat(40);
	private static final UUID DOCENTE = UUID.randomUUID();

	private final PracticalContent contenido = new PracticalContent(UUID.randomUUID(), revisado("tp1", 30), DOCENTE,
			AHORA);

	@Test
	void guarda_lo_revisado_sin_verificar() {
		assertThat(contenido.templateName()).isEqualTo("tp1");
		assertThat(contenido.suites()).isEqualTo(revisado("tp1", 30).suites());
		assertThat(contenido.isVerified()).isFalse();
		assertThat(contenido.isFrozen()).isFalse();
	}

	@Test
	void cambiarlo_borra_la_verificacion_y_guardar_lo_mismo_no() {
		contenido.verify(MAIN, TESTS, AHORA);

		contenido.change(revisado("tp1", 30), UUID.randomUUID(), AHORA.plusSeconds(1));
		assertThat(contenido.verifiedMainSha()).isEqualTo(MAIN);
		assertThat(contenido.updatedBy()).isEqualTo(DOCENTE);

		contenido.change(revisado("tp1", 31), DOCENTE, AHORA.plusSeconds(2));
		assertThat(contenido.isVerified()).isFalse();
		assertThat(contenido.verifiedMainSha()).isNull();
		assertThat(contenido.verifiedTestsSha()).isNull();
		assertThat(contenido.updatedAt()).isEqualTo(AHORA.plusSeconds(2));
	}

	@Test
	void congelado_guarda_los_commits_verificados_y_no_se_edita_ni_se_vuelve_a_verificar() {
		contenido.verify(MAIN, TESTS, AHORA);
		contenido.freeze(AHORA.plusSeconds(5));
		contenido.freeze(AHORA.plusSeconds(9));

		assertThat(contenido.frozenMainSha()).isEqualTo(MAIN);
		assertThat(contenido.frozenTestsSha()).isEqualTo(TESTS);
		assertThat(contenido.frozenAt()).isEqualTo(AHORA.plusSeconds(5));
		assertConflicto(() -> contenido.change(revisado("tp2", 30), DOCENTE, AHORA));
		assertConflicto(() -> contenido.change(revisado("tp1", 30), DOCENTE, AHORA));
		assertConflicto(() -> contenido.verify(TESTS, MAIN, AHORA));
		assertThat(contenido.templateName()).isEqualTo("tp1");
	}

	@Test
	void no_se_congela_sin_verificar() {
		assertThatThrownBy(() -> contenido.freeze(AHORA)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void la_verificacion_pide_dos_commits() {
		assertThatThrownBy(() -> contenido.verify("main", TESTS, AHORA)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> contenido.verify(MAIN, null, AHORA)).isInstanceOf(IllegalArgumentException.class);
		assertThat(contenido.isVerified()).isFalse();
	}

	private static void assertConflicto(Runnable accion) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
	}

	private static CheckedContent revisado(String nombre, int segundos) {
		return new CheckedContent("escuela-demo", nombre, GradingProfile.JAVA21_JUNIT, null, null,
				List.of(new PlanSuite("basicos", List.of("CalculadoraTest"), segundos, 10)));
	}
}
