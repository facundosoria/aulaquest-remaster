package com.aulaquest.practical.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.SuiteResult;
import com.aulaquest.practical.domain.rules.ReferenceVerdict.Round;
import com.aulaquest.practical.domain.rules.ReferenceVerdict.Status;
import com.aulaquest.practical.domain.rules.ReferenceVerdict.Verdict;
import org.junit.jupiter.api.Test;

/** Criterios 14, 15 y 40 de {@code grading-confianza}, en lo que es regla. */
class ReferenceVerdictTest {

	private static final String A = "sha256:" + "a".repeat(64);
	private static final String B = "sha256:" + "b".repeat(64);
	private static final List<PlanSuite> PLAN = List.of(new PlanSuite("a", List.of("ATest"), 30, 100));
	private static final Round.Approved APROBADA = new Round.Approved(A, Map.of("a", 3));

	@Test
	void aprueba_si_termino_y_cada_suite_del_plan_aprobo_todas_sus_pruebas() {
		assertThat(corrida(suite(3, 3, null))).isEqualTo(APROBADA);
	}

	@Test
	void no_aprueba_con_una_salteada_sin_pruebas_con_motivo_o_sin_la_suite() {
		Round noTodas = new Round.NotApproved(ReferenceVerdict.NOT_ALL_PASSED);

		assertThat(corrida(suite(2, 3, null))).isEqualTo(noTodas);
		assertThat(corrida(suite(0, 0, null))).isEqualTo(noTodas);
		assertThat(corrida(suite(3, 3, "NOT_WHOLE"))).isEqualTo(noTodas);
		assertThat(corrida()).isEqualTo(noTodas);
	}

	@Test
	void una_suite_repetida_no_dice_nada_de_la_solucion() {
		assertThat(corrida(suite(3, 3, null), suite(3, 3, null))).isEqualTo(new Round.MachineFailure());
	}

	@Test
	void cortada_o_rechazada_no_aprueba_con_su_motivo() {
		assertThat(ReferenceVerdict.round(JobStatus.DONE, Outcome.TIMEOUT, null, PLAN, List.of(), A))
				.isEqualTo(new Round.NotApproved("TIMEOUT"));
		assertThat(ReferenceVerdict.round(JobStatus.DONE, Outcome.REJECTED, "PLAN_SCHEMA", PLAN, List.of(), A))
				.isEqualTo(new Round.NotApproved("PLAN_SCHEMA"));
	}

	@Test
	void la_maquina_el_corredor_muerto_o_sin_imagen_no_dicen_nada_de_la_solucion() {
		Round falla = new Round.MachineFailure();

		assertThat(ReferenceVerdict.round(JobStatus.INFRA_FAILED, null, null, PLAN, List.of(), null)).isEqualTo(falla);
		assertThat(ReferenceVerdict.round(JobStatus.DONE, Outcome.REJECTED, "KILLED_AFTER_START", PLAN, List.of(), A))
				.isEqualTo(falla);
		assertThat(ReferenceVerdict.round(JobStatus.DONE, Outcome.COMPLETED, null, PLAN, List.of(suite(3, 3, null)), null))
				.isEqualTo(falla);
	}

	@Test
	void para_publicar_las_dos_tienen_que_dar_las_mismas_cantidades_con_la_misma_imagen() {
		assertThat(ReferenceVerdict.publish(APROBADA, APROBADA, false)).isEqualTo(new Verdict(Status.PASSED, null));
		assertThat(ReferenceVerdict.publish(APROBADA, new Round.Approved(A, Map.of("a", 4)), false))
				.isEqualTo(new Verdict(Status.NOT_PASSED, ReferenceVerdict.UNSTABLE_TEST_COUNT));
		Round.Approved otraImagen = new Round.Approved(B, Map.of("a", 4));
		assertThat(ReferenceVerdict.publish(APROBADA, otraImagen, false))
				.isEqualTo(new Verdict(Status.REPEAT_FIRST, null));
		assertThat(ReferenceVerdict.publish(APROBADA, otraImagen, true))
				.isEqualTo(new Verdict(Status.FAILED, ReferenceVerdict.IMAGE_CHANGED));
	}

	@Test
	void un_solo_control_desaprobado_no_decide() {
		Round mal = new Round.NotApproved("TIMEOUT");

		assertThat(ReferenceVerdict.control(1, APROBADA)).isEqualTo(new Verdict(Status.PASSED, null));
		assertThat(ReferenceVerdict.control(1, mal)).isEqualTo(new Verdict(Status.SECOND_ROUND, null));
		assertThat(ReferenceVerdict.control(2, APROBADA)).isEqualTo(new Verdict(Status.PASSED, null));
		assertThat(ReferenceVerdict.control(2, mal)).isEqualTo(new Verdict(Status.NOT_PASSED, "TIMEOUT"));
	}

	private static Round corrida(SuiteResult... suites) {
		return ReferenceVerdict.round(JobStatus.DONE, Outcome.COMPLETED, null, PLAN, List.of(suites), A);
	}

	private static SuiteResult suite(int aprobadas, int totales, String motivo) {
		return new SuiteResult("a", BigDecimal.ONE, BigDecimal.ONE, aprobadas, totales, motivo);
	}
}
