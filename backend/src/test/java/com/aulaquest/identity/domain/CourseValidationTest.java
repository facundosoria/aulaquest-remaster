package com.aulaquest.identity.domain;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Qué cuentas mueve la validación en un curso ({@code PLAN.md} §11 n.º 350). */
class CourseValidationTest {

	@Test
	void el_alumno_pendiente_de_curso_queda_activo_y_repetirlo_no_falla() {
		Account account = account(Role.STUDENT, AccountStatus.PENDING_COURSE);

		account.completeCourseValidation();
		account.completeCourseValidation();

		assertThat(account.status()).isEqualTo(AccountStatus.ACTIVE);
	}

	@ParameterizedTest
	@EnumSource(value = AccountStatus.class, names = "PENDING_COURSE", mode = EnumSource.Mode.EXCLUDE)
	void una_cuenta_de_alumno_en_otro_estado_no_cambia(AccountStatus status) {
		Account account = account(Role.STUDENT, status);

		account.completeCourseValidation();

		assertThat(account.status()).isEqualTo(status);
	}

	@ParameterizedTest
	@EnumSource(value = Role.class, names = "STUDENT", mode = EnumSource.Mode.EXCLUDE)
	void una_cuenta_que_no_es_de_alumno_no_cambia(Role role) {
		Account account = account(role, AccountStatus.PENDING_COURSE);

		account.completeCourseValidation();

		assertThat(account.status()).isEqualTo(AccountStatus.PENDING_COURSE);
	}

	private static Account account(Role role, AccountStatus status) {
		return new Account("persona@aulaquest.test", "Persona", "Inventada", role, status, "hash", false, Instant.EPOCH);
	}
}
