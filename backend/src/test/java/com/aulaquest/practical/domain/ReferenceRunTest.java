package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.practical.domain.ReferenceRun.SuiteRun;
import com.aulaquest.practical.domain.rules.ContentVersion;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La prueba de la solución: sus trabajos, sus vueltas y un solo cierre. */
class ReferenceRunTest {

	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");
	private static final ContentVersion VERSION = new ContentVersion("a".repeat(40), "b".repeat(40), "c".repeat(64));
	private static final String IMAGEN = "sha256:" + "d".repeat(64);
	private static final List<SuiteRun> SUITES = List.of(new SuiteRun("basicos", 10, 10, null));
	private static final Map<String, Integer> CANTIDADES = Map.of("basicos", 10);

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

	@Test
	void tiene_3_trabajos_por_vuelta_y_3_vueltas_para_publicar_o_2_en_un_control() {
		ReferenceRun publicar = encolada(ReferenceRun.publish(UUID.randomUUID(), VERSION, UUID.randomUUID(), AHORA));
		siguienteTrabajo(publicar);
		siguienteTrabajo(publicar);
		assertThat(publicar.requestKey()).endsWith(":r1:j3");
		assertThatThrownBy(() -> publicar.nextJob(AHORA)).isInstanceOf(IllegalStateException.class);
		siguienteVuelta(publicar);
		assertThat(publicar.requestKey()).endsWith(":r2:j1");
		siguienteVuelta(publicar);
		assertThatThrownBy(() -> publicar.nextRound(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(publicar.requestKey()).endsWith(":r3:j1");

		ReferenceRun control = encolada(control());
		siguienteVuelta(control);
		assertThatThrownBy(() -> control.nextRound(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(control.round()).isEqualTo(2);
	}

	@Test
	void con_el_trabajo_sin_encolar_no_avanza_ni_aprueba_y_no_se_encola_dos_veces() {
		ReferenceRun prueba = control();

		for (Consumer<ReferenceRun> accion : List.<Consumer<ReferenceRun>>of(ReferenceRunTest::correr,
				p -> p.nextJob(AHORA), p -> p.nextRound(AHORA), p -> p.pass(AHORA))) {
			assertThatThrownBy(() -> accion.accept(prueba)).isInstanceOf(IllegalStateException.class);
		}
		prueba.enqueued();
		assertThatThrownBy(prueba::enqueued).isInstanceOf(IllegalStateException.class);
		// Sin una corrida aprobada anotada no hay qué aprobar.
		assertThatThrownBy(() -> prueba.pass(AHORA)).isInstanceOf(IllegalStateException.class);
		prueba.ran(Outcome.COMPLETED, IMAGEN, SUITES, Map.of(), AHORA, AHORA);
		assertThatThrownBy(() -> prueba.pass(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> prueba.ran(Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, AHORA, AHORA.minusNanos(1)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void lo_anotado_es_de_la_ultima_corrida() {
		ReferenceRun prueba = encolada(control());
		correr(prueba);
		siguienteVuelta(prueba);
		Instant despues = AHORA.plusSeconds(700);
		prueba.ran(Outcome.TIMEOUT, null, List.of(), Map.of(), despues, despues.plusSeconds(120));

		assertThat(prueba.outcome()).isEqualTo(Outcome.TIMEOUT);
		assertThat(prueba.image()).isNull();
		assertThat(prueba.suiteCounts()).isEmpty();
		assertThat(prueba.suites()).isEmpty();
		assertThat(prueba.runStartedAt()).isEqualTo(despues);
		assertThat(prueba.runFinishedAt()).isEqualTo(despues.plusSeconds(120));
	}

	@Test
	void de_un_estado_final_no_se_sale() {
		List<Consumer<ReferenceRun>> cierres = List.of(p -> p.pass(AHORA), p -> p.notPass("NOT_ALL_PASSED", AHORA),
				p -> p.fail("GRADER_FAILED", AHORA), p -> p.supersede(AHORA));
		List<ReferenceRunStatus> finales = List.of(ReferenceRunStatus.PASSED, ReferenceRunStatus.NOT_PASSED,
				ReferenceRunStatus.FAILED, ReferenceRunStatus.SUPERSEDED);
		for (int i = 0; i < cierres.size(); i++) {
			ReferenceRun prueba = encolada(control());
			correr(prueba);
			cierres.get(i).accept(prueba);
			assertThat(prueba.status()).isEqualTo(finales.get(i));
			assertThat(prueba.finishedAt()).isEqualTo(AHORA);

			for (Consumer<ReferenceRun> cierre : cierres) {
				assertThatThrownBy(() -> cierre.accept(prueba)).isInstanceOf(IllegalStateException.class);
			}
			for (Consumer<ReferenceRun> accion : List.<Consumer<ReferenceRun>>of(ReferenceRun::enqueued,
					ReferenceRunTest::correr, p -> p.nextJob(AHORA), p -> p.nextRound(AHORA))) {
				assertThatThrownBy(() -> accion.accept(prueba)).isInstanceOf(IllegalStateException.class);
			}
			assertThat(prueba.status()).isEqualTo(finales.get(i));
		}
	}

	@Test
	void reemplazar_o_fallar_vale_con_el_trabajo_sin_encolar() {
		ReferenceRun prueba = control();
		prueba.supersede(AHORA);

		assertThat(prueba.nextJobAt()).isNull();
		assertThat(prueba.reason()).isNull();
	}

	private static ReferenceRun control() {
		return ReferenceRun.control(UUID.randomUUID(), VERSION, null, AHORA, AHORA);
	}

	private static ReferenceRun encolada(ReferenceRun prueba) {
		prueba.enqueued();
		return prueba;
	}

	private static void correr(ReferenceRun prueba) {
		prueba.ran(Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, AHORA, AHORA.plusSeconds(30));
	}

	private static void siguienteTrabajo(ReferenceRun prueba) {
		prueba.nextJob(AHORA);
		prueba.enqueued();
	}

	private static void siguienteVuelta(ReferenceRun prueba) {
		prueba.nextRound(AHORA);
		prueba.enqueued();
	}
}
