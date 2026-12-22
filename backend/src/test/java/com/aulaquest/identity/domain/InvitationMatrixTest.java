package com.aulaquest.identity.domain;

import java.util.Arrays;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Quién invita a quién: las 16 combinaciones. */
class InvitationMatrixTest {

	@ParameterizedTest
	@CsvSource({
			"ADMIN, ADMIN, true", "ADMIN, GESTOR, true", "ADMIN, PROFESSOR, true", "ADMIN, STUDENT, true",
			"GESTOR, ADMIN, false", "GESTOR, GESTOR, true", "GESTOR, PROFESSOR, true", "GESTOR, STUDENT, true",
			"PROFESSOR, ADMIN, false", "PROFESSOR, GESTOR, false", "PROFESSOR, PROFESSOR, false",
			"PROFESSOR, STUDENT, false",
			"STUDENT, ADMIN, false", "STUDENT, GESTOR, false", "STUDENT, PROFESSOR, false", "STUDENT, STUDENT, false"})
	void quien_invita_a_quien(Role inviter, Role invited, boolean allowed) {
		assertThat(InvitationPolicy.mayInvite(inviter, invited)).isEqualTo(allowed);
	}

	@ParameterizedTest
	@EnumSource(Role.class)
	void el_permiso_de_invitar_lo_tienen_solo_los_roles_que_pueden_invitar_a_alguien(Role role) {
		assertThat(IdentityPermissions.of(role).contains(IdentityPermissions.ACCOUNTS_INVITE))
				.isEqualTo(Arrays.stream(Role.values()).anyMatch(invited -> InvitationPolicy.mayInvite(role, invited)));
	}
}
