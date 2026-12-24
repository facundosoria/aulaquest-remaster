package com.aulaquest.identity.domain;

import java.util.List;

import com.aulaquest.identity.domain.Account.FieldProblem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que se le contesta a otro módulo sobre los datos de un alumno antes de invitarlo. */
class ReglasDeAlumnoTest {

	private static final FieldProblem FIRST_NAMES = new FieldProblem("first_names", "invalid_name");
	private static final FieldProblem LAST_NAMES = new FieldProblem("last_names", "invalid_name");
	private static final FieldProblem EMAIL = new FieldProblem("email", "invalid_email");
	private static final FieldProblem DOMAIN = new FieldProblem("email", "domain_not_allowed");

	@Test
	void los_datos_que_acepta_una_cuenta_no_tienen_problemas() {
		assertThat(problems("  Alumna@Example.COM ", "María José", "Núñez-O'Brien")).isEmpty();
		assertThat(Account.problemsWith("alumna@example.com", "Ana", "Paz", List.of("@Example.com"))).isEmpty();
		String longest = "a".repeat(243) + "@example.com";
		assertThat(longest).hasSize(255);
		assertThat(problems(longest, "한".repeat(100), "a".repeat(100))).isEmpty();
	}

	@Test
	void cada_dato_malo_se_informa_por_su_columna() {
		assertThat(problems("sin arroba", "Juan (h)", "Paz\u0000")).containsExactly(EMAIL, FIRST_NAMES, LAST_NAMES);
		assertThat(problems("a".repeat(244) + "@example.com", "n".repeat(101), "a".repeat(101)))
				.containsExactly(EMAIL, FIRST_NAMES, LAST_NAMES);
		assertThat(problems(null, null, " ")).containsExactly(EMAIL, FIRST_NAMES, LAST_NAMES);
		assertThat(Account.problemsWith("a@otro.example.com", "Ana", "Paz", List.of("example.com")))
				.containsExactly(DOMAIN);
	}

	private static List<FieldProblem> problems(String email, String firstNames, String lastNames) {
		return Account.problemsWith(email, firstNames, lastNames, List.of());
	}
}
