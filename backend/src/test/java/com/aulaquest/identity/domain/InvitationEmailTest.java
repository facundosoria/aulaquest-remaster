package com.aulaquest.identity.domain;

import java.util.List;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvitationEmailTest {

	@ParameterizedTest
	@ValueSource(strings = {"a@@escuela.test", "a@otra.test@escuela.test", "escuela.test", "@escuela.test", "a@"})
	void el_correo_de_una_invitacion_lleva_una_sola_arroba_y_algo_a_cada_lado(String email) {
		assertThatThrownBy(() -> InvitationPolicy.normalizeEmail(email)).isInstanceOf(ProblemException.class);
	}

	@Test
	void sin_dominios_vale_cualquiera_y_con_dominios_solo_uno_exacto() {
		assertThat(InvitationPolicy.isAllowedDomain(List.of(), "a@otra.test")).isTrue();
		List<String> domains = List.of("@Escuela.TEST ", "anexo.test");
		assertThat(InvitationPolicy.isAllowedDomain(domains, InvitationPolicy.normalizeEmail(" A@ESCUELA.test "))).isTrue();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "a@anexo.test")).isTrue();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "a@alumnos.escuela.test")).isFalse();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "a@otraescuela.test")).isFalse();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "escuela.test@otra.test")).isFalse();
	}
}
