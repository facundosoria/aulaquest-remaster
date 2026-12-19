package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EnrollmentTest {

	private static final Instant NOW = Instant.parse("2027-03-02T15:00:00Z");
	private static final Instant LATER = NOW.plusSeconds(3600);
	private static final UUID COHORT = UUID.randomUUID();
	private static final UUID STUDENT = UUID.randomUUID();
	private static final UUID PROFESSOR = UUID.randomUUID();

	@Test
	void nace_pendiente_con_el_legajo_sin_espacios() {
		Enrollment enrollment = Enrollment.pending(COHORT, STUDENT, "  12345 ", NOW);

		assertThat(enrollment.status()).isEqualTo(EnrollmentStatus.PENDING);
		assertThat(enrollment.type()).isEqualTo(EnrollmentType.INVITATION_CODE);
		assertThat(enrollment.studentNumber()).isEqualTo("12345");
		assertThat(enrollment.enrolledAt()).isEqualTo(NOW);
		assertThat(enrollment.isActive()).isTrue();
		assertThat(enrollment.holdsPlace()).isTrue();
		assertThat(enrollment.finalStatus()).isNull();
	}

	@Test
	void el_legajo_es_obligatorio_y_tiene_hasta_treinta_caracteres() {
		assertThat(Enrollment.pending(COHORT, STUDENT, "9".repeat(30), NOW).studentNumber()).hasSize(30);
		rejected(() -> Enrollment.pending(COHORT, STUDENT, "9".repeat(31), NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> Enrollment.pending(COHORT, STUDENT, "   ", NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> Enrollment.pending(COHORT, STUDENT, null, NOW), ProblemType.VALIDATION_ERROR);
	}

	@Test
	void aprobarla_la_valida_con_su_motivo_y_solo_una_vez() {
		Enrollment enrollment = pending();

		enrollment.approve("  Legajo verificado ", PROFESSOR, LATER);

		assertThat(enrollment.status()).isEqualTo(EnrollmentStatus.VALIDATED);
		assertThat(enrollment.type()).isEqualTo(EnrollmentType.MANUAL_TEACHER);
		assertThat(enrollment.decisionReason()).isEqualTo("Legajo verificado");
		assertThat(enrollment.isValidatedAndActive()).isTrue();
		rejected(() -> enrollment.approve("otra vez", PROFESSOR, LATER), ProblemType.CONFLICT);
		rejected(() -> enrollment.reject("tarde", PROFESSOR, LATER), ProblemType.CONFLICT);
	}

	@Test
	void rechazarla_libera_el_lugar() {
		Enrollment enrollment = pending();

		enrollment.reject("No es de esta comisión", PROFESSOR, LATER);

		assertThat(enrollment.status()).isEqualTo(EnrollmentStatus.REJECTED);
		assertThat(enrollment.type()).isEqualTo(EnrollmentType.INVITATION_CODE);
		assertThat(enrollment.holdsPlace()).isFalse();
		assertThat(enrollment.isActive()).isTrue();
		rejected(() -> enrollment.approve("cambié de idea", PROFESSOR, LATER), ProblemType.CONFLICT);
	}

	@Test
	void el_motivo_es_obligatorio_y_tiene_hasta_quinientos_caracteres() {
		rejected(() -> pending().approve(null, PROFESSOR, LATER), ProblemType.VALIDATION_ERROR);
		rejected(() -> pending().approve(" ", PROFESSOR, LATER), ProblemType.VALIDATION_ERROR);
		rejected(() -> pending().reject("x".repeat(501), PROFESSOR, LATER), ProblemType.VALIDATION_ERROR);
		rejected(() -> pending().withdraw("", PROFESSOR, LATER), ProblemType.VALIDATION_ERROR);
		Enrollment enrollment = pending();
		enrollment.reject("x".repeat(500), PROFESSOR, LATER);
		assertThat(enrollment.decisionReason()).hasSize(500);
	}

	@Test
	void retirarla_la_desactiva_y_deja_registro_de_quien_y_por_que() {
		Enrollment enrollment = pending();
		enrollment.approve("ok", PROFESSOR, NOW);

		EnrollmentWithdrawal withdrawal = enrollment.withdraw(" Dejó de venir ", PROFESSOR, LATER);

		assertThat(enrollment.isActive()).isFalse();
		assertThat(enrollment.holdsPlace()).isFalse();
		assertThat(enrollment.isValidatedAndActive()).isFalse();
		assertThat(withdrawal.reason()).isEqualTo("Dejó de venir");
		assertThat(withdrawal.withdrawnBy()).isEqualTo(PROFESSOR);
		assertThat(withdrawal.withdrawnAt()).isEqualTo(LATER);
		rejected(() -> enrollment.withdraw("otra vez", PROFESSOR, LATER), ProblemType.CONFLICT);
	}

	@Test
	void se_retira_una_pendiente_pero_no_una_rechazada() {
		Enrollment waiting = pending();
		waiting.withdraw("Se equivocó de cohorte", PROFESSOR, LATER);
		assertThat(waiting.isActive()).isFalse();

		Enrollment rejected = pending();
		rejected.reject("no", PROFESSOR, LATER);
		rejected(() -> rejected.withdraw("ya estaba rechazada", PROFESSOR, LATER), ProblemType.CONFLICT);
		rejected(() -> waiting.approve("tarde", PROFESSOR, LATER), ProblemType.CONFLICT);
	}

	@Test
	void la_condicion_final_es_solo_de_quien_cursa_y_se_puede_reemplazar() {
		Enrollment enrollment = pending();
		rejected(() -> enrollment.recordFinalStatus(FinalStatus.REGULAR, PROFESSOR, LATER), ProblemType.CONFLICT);

		enrollment.approve("ok", PROFESSOR, NOW);
		enrollment.recordFinalStatus(FinalStatus.REGULAR, PROFESSOR, LATER);
		enrollment.recordFinalStatus(FinalStatus.PROMOTED, PROFESSOR, LATER);
		assertThat(enrollment.finalStatus()).isEqualTo(FinalStatus.PROMOTED);
		rejected(() -> enrollment.recordFinalStatus(null, PROFESSOR, LATER), ProblemType.VALIDATION_ERROR);

		enrollment.withdraw("abandonó", PROFESSOR, LATER);
		rejected(() -> enrollment.recordFinalStatus(FinalStatus.DROPPED_OUT, PROFESSOR, LATER), ProblemType.CONFLICT);

		Enrollment rejected = pending();
		rejected.reject("no", PROFESSOR, LATER);
		rejected(() -> rejected.recordFinalStatus(FinalStatus.NOT_REGULAR, PROFESSOR, LATER), ProblemType.CONFLICT);
	}

	private static Enrollment pending() {
		return Enrollment.pending(COHORT, STUDENT, "12345", NOW);
	}

	private static void rejected(ThrowingCallable call, ProblemType type) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(type));
	}
}
