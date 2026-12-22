package com.aulaquest.identity.domain;

import java.util.List;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvitationEmailTest {

	/** Espacios que {@code strip()} no quita, invisibles, controles y las formas que otro lector parte distinto. */
	@ParameterizedTest
	@ValueSource(strings = {"a@@escuela.test", "a@otra.test@escuela.test", "escuela.test", "@escuela.test", "a@",
			"a b@escuela.test", "a\u00a0b@escuela.test", "a\u2007b@escuela.test", "a\u202fb@escuela.test",
			"admin\u200b@escuela.test", "admin\u202e@escuela.test", "admin\u0001@escuela.test", "a\nb@escuela.test",
			"admin\u3164@escuela.test", "victima@escuela.test(x)", "x<victima@escuela.test>", "a,b@escuela.test",
			"\"a\"@escuela.test", "a@escuela.test.", ".a@escuela.test", "a..b@escuela.test", "a@-escuela.test",
			"a@escuela..test", "\u0430na@escuela.test", "a@\u0435scuela.test", "a@compa\u00f1ia.test"})
	void el_correo_de_una_cuenta_nueva_solo_lleva_lo_de_la_lista(String email) {
		assertThatThrownBy(() -> Account.normalizeEmail(email)).isInstanceOf(ProblemException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"ana.perez+aula@escuela.test", "o'brien_2%x-y@sub.anexo-1.test",
			"compa\u00f1era.jos\u00e9@escuela.test"})
	void un_correo_corriente_entra(String email) {
		assertThat(Account.normalizeEmail(email)).isEqualTo(email);
	}

	@Test
	void sin_dominios_vale_cualquiera_y_con_dominios_solo_uno_exacto() {
		assertThat(InvitationPolicy.isAllowedDomain(List.of(), "a@otra.test")).isTrue();
		List<String> domains = List.of("@Escuela.TEST ", "anexo.test");
		assertThat(InvitationPolicy.isAllowedDomain(domains, Account.normalizeEmail(" A@ESCUELA.test "))).isTrue();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "a@anexo.test")).isTrue();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "a@alumnos.escuela.test")).isFalse();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "a@otraescuela.test")).isFalse();
		assertThat(InvitationPolicy.isAllowedDomain(domains, "escuela.test@otra.test")).isFalse();
	}
}
