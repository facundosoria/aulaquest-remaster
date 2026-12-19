package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.aulaquest.identity.domain.AccountStatus.ACTIVE;
import static com.aulaquest.identity.domain.AccountStatus.DEACTIVATED;
import static com.aulaquest.identity.domain.AccountStatus.PENDING_COURSE;
import static com.aulaquest.identity.domain.AccountStatus.PENDING_EMAIL;
import static com.aulaquest.identity.domain.AccountStatus.SUSPENDED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

	private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

	@ParameterizedTest
	@EnumSource(AccountStatus.class)
	void de_cada_estado_se_pasa_solo_a_los_que_dice_la_regla(AccountStatus from) {
		Set<AccountStatus> allowed = switch (from) {
			case PENDING_EMAIL -> EnumSet.of(ACTIVE, PENDING_COURSE, DEACTIVATED);
			case PENDING_COURSE -> EnumSet.of(ACTIVE, DEACTIVATED);
			case ACTIVE -> EnumSet.of(SUSPENDED, DEACTIVATED);
			case SUSPENDED -> EnumSet.of(ACTIVE, DEACTIVATED);
			case DEACTIVATED -> EnumSet.noneOf(AccountStatus.class);
		};

		assertThat(EnumSet.allOf(AccountStatus.class)).allSatisfy(to ->
				assertThat(from.canBecome(to)).as("%s -> %s", from, to).isEqualTo(allowed.contains(to)));
	}

	@Test
	void entran_las_activas_y_los_alumnos_que_esperan_curso() {
		assertThat(EnumSet.allOf(AccountStatus.class)).filteredOn(AccountStatus::canSignIn)
				.containsExactlyInAnyOrder(ACTIVE, PENDING_COURSE);
	}

	@Test
	void al_confirmar_el_email_un_alumno_queda_esperando_curso_y_el_resto_queda_activo() {
		Account student = account(Role.STUDENT, PENDING_EMAIL);
		Account professor = account(Role.PROFESSOR, PENDING_EMAIL);

		student.activate();
		professor.activate();

		assertThat(student.status()).isEqualTo(PENDING_COURSE);
		assertThat(professor.status()).isEqualTo(ACTIVE);
	}

	@Test
	void una_cuenta_desactivada_no_vuelve() {
		Account account = account(Role.ADMIN, ACTIVE);
		account.deactivate(NOW);

		assertThatThrownBy(account::activate).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(ProblemType.CONFLICT));
	}

	@Test
	void el_email_se_guarda_en_minusculas_y_sin_espacios_alrededor() {
		assertThat(Account.normalizeEmail("  Ana.Perez@Escuela.TEST ")).isEqualTo("ana.perez@escuela.test");
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", "sin-arroba", "@sin-nombre.test", "con espacio@escuela.test", "ana@escuela\t.test"})
	void un_email_sin_forma_de_email_se_rechaza(String email) {
		assertThatThrownBy(() -> Account.normalizeEmail(email)).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}

	private static Account account(Role role, AccountStatus status) {
		return new Account("ana@escuela.test", "Ana", "Pérez", role, status, "hash", false, NOW);
	}
}
