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
		ReferenceRun publicar = encolada(publicar());
		siguienteTrabajo(publicar);
		siguienteTrabajo(publicar);
		assertThat(publicar.requestKey()).endsWith(":r1:j3");
		assertThatThrownBy(() -> publicar.nextJob(publicar.requestKey(), AHORA)).isInstanceOf(IllegalStateException.class);
		siguienteVuelta(publicar);
		assertThat(publicar.requestKey()).endsWith(":r2:j1");
		siguienteVuelta(publicar);
		correr(publicar);
		assertThatThrownBy(() -> publicar.nextRound(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(publicar.requestKey()).endsWith(":r3:j1");

		ReferenceRun control = encolada(control());
		siguienteVuelta(control);
		correr(control);
		assertThatThrownBy(() -> control.nextRound(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(control.round()).isEqualTo(2);
	}

	@Test
	void con_el_trabajo_sin_encolar_no_avanza_ni_decide_y_no_se_encola_dos_veces() {
		ReferenceRun prueba = control();

		for (Consumer<ReferenceRun> accion : List.<Consumer<ReferenceRun>>of(ReferenceRunTest::correr,
				p -> p.nextJob(p.requestKey(), AHORA), p -> p.nextRound(AHORA), p -> p.pass(AHORA),
				p -> p.notPass("NOT_ALL_PASSED", AHORA))) {
			assertThatThrownBy(() -> accion.accept(prueba)).isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("sin su trabajo encolado");
		}
		prueba.enqueued();
		assertThatThrownBy(prueba::enqueued).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void sin_haber_corrido_no_se_decide_ni_se_da_otra_vuelta() {
		ReferenceRun prueba = encolada(control());

		for (Consumer<ReferenceRun> accion : List.<Consumer<ReferenceRun>>of(p -> p.pass(AHORA),
				p -> p.notPass("NOT_ALL_PASSED", AHORA), p -> p.nextRound(AHORA))) {
			assertThatThrownBy(() -> accion.accept(prueba)).isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("sin la corrida vigente");
		}
	}

	@Test
	void para_publicar_no_aprueba_con_una_sola_vuelta() {
		ReferenceRun prueba = encolada(publicar());
		correr(prueba);

		assertThatThrownBy(() -> prueba.pass(AHORA)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("dos veces");
		siguienteVuelta(prueba);
		correr(prueba);
		prueba.pass(AHORA);
		assertThat(prueba.status()).isEqualTo(ReferenceRunStatus.PASSED);
	}

	@Test
	void una_vuelta_encolada_y_sin_correr_no_aprueba_con_lo_de_la_anterior() {
		ReferenceRun prueba = encolada(publicar());
		correr(prueba);
		siguienteVuelta(prueba);

		assertThatThrownBy(() -> prueba.pass(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> prueba.notPass("UNSTABLE_TEST_COUNT", AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(prueba.status()).isEqualTo(ReferenceRunStatus.QUEUED);
	}

	@Test
	void una_corrida_que_no_termino_o_sin_cantidades_no_aprueba() {
		for (Consumer<ReferenceRun> corrida : List.<Consumer<ReferenceRun>>of(
				p -> p.ran(p.requestKey(), Outcome.TIMEOUT, IMAGEN, SUITES, CANTIDADES, AHORA, AHORA),
				p -> p.ran(p.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, Map.of(), AHORA, AHORA),
				p -> p.ran(p.requestKey(), Outcome.COMPLETED, null, SUITES, CANTIDADES, AHORA, AHORA))) {
			ReferenceRun prueba = encolada(control());
			corrida.accept(prueba);

			assertThatThrownBy(() -> prueba.pass(AHORA)).isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("corrida aprobada");
		}
	}

	@Test
	void un_aviso_repetido_de_la_vuelta_anterior_no_pasa_por_la_nueva() {
		ReferenceRun prueba = encolada(publicar());
		String primera = prueba.requestKey();
		correr(prueba);
		siguienteVuelta(prueba);

		assertThatThrownBy(() -> correr(prueba, primera)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("no es la del trabajo vigente");
		assertThatThrownBy(() -> prueba.nextJob(primera, AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> prueba.pass(AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(prueba.jobCount()).isEqualTo(1);
	}

	@Test
	void el_mismo_trabajo_repetido_no_cambia_nada_y_con_otro_contenido_no_pisa() {
		ReferenceRun prueba = encolada(control());
		Instant fino = AHORA.plusNanos(1_234_567);
		assertThat(prueba.ran(prueba.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, fino, fino)).isTrue();

		assertThat(prueba.ran(prueba.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, fino, fino)).isFalse();
		for (Consumer<ReferenceRun> otra : List.<Consumer<ReferenceRun>>of(
				p -> p.ran(p.requestKey(), Outcome.TIMEOUT, IMAGEN, SUITES, CANTIDADES, fino, fino),
				p -> p.ran(p.requestKey(), Outcome.COMPLETED, "sha256:otra", SUITES, CANTIDADES, fino, fino),
				p -> p.ran(p.requestKey(), Outcome.COMPLETED, IMAGEN, List.of(), CANTIDADES, fino, fino),
				p -> p.ran(p.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, Map.of("basicos", 11), fino, fino),
				p -> p.ran(p.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, AHORA, fino),
				p -> p.ran(p.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, fino, fino.plusSeconds(1)))) {
			assertThatThrownBy(() -> otra.accept(prueba)).isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("otro contenido");
		}
		// Ya anotó: no fue una falla de la máquina.
		assertThatThrownBy(() -> prueba.nextJob(prueba.requestKey(), AHORA)).isInstanceOf(IllegalStateException.class);
		assertThat(prueba.suiteCounts()).isEqualTo(CANTIDADES);
		assertThat(prueba.image()).isEqualTo(IMAGEN);
	}

	/** Sin nada anotado: lo único que frena el aviso repetido es la clave. */
	@Test
	void un_aviso_repetido_de_una_falla_de_la_maquina_no_gasta_otro_trabajo() {
		ReferenceRun prueba = encolada(control());
		String primera = prueba.requestKey();
		siguienteTrabajo(prueba);

		assertThatThrownBy(() -> prueba.nextJob(primera, AHORA)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("no es la del trabajo vigente");
		assertThat(prueba.jobCount()).isEqualTo(2);
	}

	/** La base guarda microsegundos. */
	@Test
	void las_horas_se_recortan_a_microsegundos() {
		ReferenceRun prueba = encolada(control());
		prueba.ran(prueba.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, AHORA.plusNanos(1_999),
				AHORA.plusNanos(2_999));

		assertThat(prueba.runStartedAt()).isEqualTo(AHORA.plusNanos(1_000));
		assertThat(prueba.runFinishedAt()).isEqualTo(AHORA.plusNanos(2_000));
	}

	@Test
	void dar_por_fallida_vale_con_el_trabajo_sin_encolar() {
		ReferenceRun prueba = control();
		prueba.fail("GRADER_FAILED", AHORA);

		assertThat(prueba.status()).isEqualTo(ReferenceRunStatus.FAILED);
		assertThat(prueba.nextJobAt()).isNull();
	}

	@Test
	void lo_anotado_es_de_la_ultima_corrida() {
		ReferenceRun prueba = encolada(control());
		correr(prueba);
		siguienteVuelta(prueba);
		Instant despues = AHORA.plusSeconds(700);
		prueba.ran(prueba.requestKey(), Outcome.TIMEOUT, null, List.of(), Map.of(), despues, despues.plusSeconds(120));

		assertThat(prueba.runKey()).isEqualTo(prueba.requestKey());
		assertThat(prueba.outcome()).isEqualTo(Outcome.TIMEOUT);
		assertThat(prueba.image()).isNull();
		assertThat(prueba.suiteCounts()).isEmpty();
		assertThat(prueba.suites()).isEmpty();
		assertThat(prueba.runStartedAt()).isEqualTo(despues);
		assertThat(prueba.runFinishedAt()).isEqualTo(despues.plusSeconds(120));
		ReferenceRun otra = encolada(control());
		assertThatThrownBy(() -> otra.ran(otra.requestKey(), Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, AHORA,
				AHORA.minusNanos(1))).isInstanceOf(IllegalArgumentException.class);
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
					ReferenceRunTest::correr, p -> p.nextJob(p.requestKey(), AHORA), p -> p.nextRound(AHORA))) {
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

	private static ReferenceRun publicar() {
		return ReferenceRun.publish(UUID.randomUUID(), VERSION, UUID.randomUUID(), AHORA);
	}

	private static ReferenceRun encolada(ReferenceRun prueba) {
		prueba.enqueued();
		return prueba;
	}

	private static void correr(ReferenceRun prueba) {
		correr(prueba, prueba.requestKey());
	}

	private static void correr(ReferenceRun prueba, String clave) {
		prueba.ran(clave, Outcome.COMPLETED, IMAGEN, SUITES, CANTIDADES, AHORA, AHORA.plusSeconds(30));
	}

	private static void siguienteTrabajo(ReferenceRun prueba) {
		prueba.nextJob(prueba.requestKey(), AHORA);
		prueba.enqueued();
	}

	/** Corre la vuelta vigente, si falta, y pasa a la siguiente. */
	private static void siguienteVuelta(ReferenceRun prueba) {
		if (!prueba.requestKey().equals(prueba.runKey())) {
			correr(prueba);
		}
		prueba.nextRound(AHORA);
		prueba.enqueued();
	}
}
