package com.aulaquest.courses.domain.rules;

import java.time.LocalDate;

import com.aulaquest.courses.domain.rules.EnrollmentRules.Closed;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EnrollmentRulesTest {

	private static final LocalDate MARZO_1 = LocalDate.of(2027, 3, 1);
	private static final LocalDate MARZO_15 = LocalDate.of(2027, 3, 15);

	@Test
	void el_periodo_incluye_el_primer_y_el_ultimo_dia() {
		EnrollmentRules rules = new EnrollmentRules(MARZO_1, MARZO_15, null);

		assertThat(rules.isOpenOn(MARZO_1.minusDays(1))).isFalse();
		assertThat(rules.isOpenOn(MARZO_1)).isTrue();
		assertThat(rules.isOpenOn(MARZO_15)).isTrue();
		assertThat(rules.isOpenOn(MARZO_15.plusDays(1))).isFalse();
	}

	@Test
	void sin_apertura_o_sin_cierre_ese_lado_no_limita() {
		assertThat(new EnrollmentRules(null, MARZO_15, null).isOpenOn(LocalDate.of(2000, 1, 1))).isTrue();
		assertThat(new EnrollmentRules(null, MARZO_15, null).isOpenOn(MARZO_15.plusDays(1))).isFalse();
		assertThat(new EnrollmentRules(MARZO_1, null, null).isOpenOn(LocalDate.of(2100, 1, 1))).isTrue();
		assertThat(new EnrollmentRules(MARZO_1, null, null).isOpenOn(MARZO_1.minusDays(1))).isFalse();
		assertThat(EnrollmentRules.NONE.isOpenOn(MARZO_1)).isTrue();
	}

	@Test
	void la_cohorte_se_llena_cuando_los_ocupados_llegan_al_maximo() {
		EnrollmentRules rules = new EnrollmentRules(null, null, 30);

		assertThat(rules.isFull(29)).isFalse();
		assertThat(rules.isFull(30)).isTrue();
		assertThat(rules.isFull(31)).isTrue();
		assertThat(EnrollmentRules.NONE.isFull(Long.MAX_VALUE)).isFalse();
		assertThat(new EnrollmentRules(null, null, 1).isFull(0)).isFalse();
		assertThat(new EnrollmentRules(null, null, 1).isFull(1)).isTrue();
	}

	@Test
	void el_motivo_se_mira_en_orden_estado_periodo_y_lugar() {
		EnrollmentRules rules = new EnrollmentRules(MARZO_1, MARZO_15, 2);

		assertThat(rules.check(true, MARZO_15, 1)).isEmpty();
		assertThat(rules.check(false, MARZO_15, 1)).contains(Closed.NOT_ACTIVE);
		assertThat(rules.check(false, MARZO_15.plusDays(1), 2)).contains(Closed.NOT_ACTIVE);
		assertThat(rules.check(true, MARZO_15.plusDays(1), 1)).contains(Closed.CLOSED);
		assertThat(rules.check(true, MARZO_15.plusDays(1), 2)).contains(Closed.CLOSED);
		assertThat(rules.check(true, MARZO_15, 2)).contains(Closed.FULL);
	}

	@Test
	void reglas_que_se_contradicen_no_se_aceptan() {
		assertThat(new EnrollmentRules(MARZO_1, MARZO_1, 1)).isNotNull();
		assertThatThrownBy(() -> new EnrollmentRules(MARZO_15, MARZO_1, null))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
		assertThatThrownBy(() -> new EnrollmentRules(null, null, 0)).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> new EnrollmentRules(null, null, -5)).isInstanceOf(ProblemException.class);
	}
}
