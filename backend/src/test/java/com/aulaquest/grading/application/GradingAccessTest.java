package com.aulaquest.grading.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

/** La tabla "Quién puede qué" de la spec, rol por rol. */
class GradingAccessTest {

	private final GradingAccess access = new GradingAccess();

	@Test
	void cada_rol_tiene_los_permisos_de_la_tabla() {
		assertThat(access.forRole("ADMIN")).containsExactlyInAnyOrder("grading.profiles.read", "grading.jobs.read-all");
		assertThat(access.forRole("GESTOR")).containsExactly("grading.profiles.read");
		assertThat(access.forRole("PROFESSOR")).containsExactly("grading.profiles.read");
		assertThat(access.forRole("STUDENT")).isEmpty();
		assertThat(access.forRole("admin")).isEmpty();
		assertThat(access.forRole("")).isEmpty();
	}

	@Test
	void solo_da_permisos_propios() {
		for (String role : Set.of("ADMIN", "GESTOR", "PROFESSOR", "STUDENT")) {
			assertThat(access.forRole(role)).allMatch(permission -> permission.startsWith("grading."));
		}
	}
}
