package com.aulaquest.identity.domain;

import java.time.Instant;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Qué se puede escribir como nombre o apellido. Va al cuerpo de los correos, así que no puede armar un enlace. */
class AccountNameTest {

	@ParameterizedTest
	@ValueSource(strings = {"J.R.R.", "M. Á.", "J.-P.", "O'Brien", "D’Angelo", "Núñez-Pérez", "Pérez Jr.", "Jr.",
			"de prueba docente2", "Gal·la", "Дмитрий", "محمد", "प्रिया", "王小明", "Nu\u0301n\u0303ez", "A\u0301.B."})
	void un_nombre_real_entra(String name) {
		Account account = account(name, name);
		assertThat(account.firstNames()).isEqualTo(name);
		assertThat(account.lastNames()).isEqualTo(name);
	}

	@ParameterizedTest
	@ValueSource(strings = {"sitio.malo", "Entrá a sitio.malo", "www.x.com", "a.x.com", "x.co", "192.0.2.1", "http://x",
			"a/b", "ana@x", "a:b", "Ana\nPérez", "Ana\r\nPérez", "Ana\tPérez", "Ana\u0001", "Ana\u00a0Pérez",
			"Ana\u200bPérez", "Ana\u202ePérez", "Ana\u3164Pérez", "Ana\ufe0f", "sitio\u3002malo", "sitio\uff0emalo",
			"sitio\uff61malo", "sitio\u2024malo"})
	void lo_que_no_esta_en_la_lista_no_entra_ni_como_nombre_ni_como_apellido(String name) {
		assertThatThrownBy(() -> account(name, "Pérez")).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> account("Ana", name)).isInstanceOf(ProblemException.class);
	}

	/** Los apóstrofos que dejan algunos teclados: el acento agudo suelto (U+00B4) y la comilla de apertura (U+2018). */
	@ParameterizedTest
	@ValueSource(strings = {"D\u00b4Angelo", "O\u2018Brien"})
	void el_apostrofo_que_deja_el_teclado_entra(String name) {
		assertThat(account(name, name).lastNames()).isEqualTo(name);
	}

	private static Account account(String firstNames, String lastNames) {
		return new Account("ana@escuela.test", firstNames, lastNames, Role.STUDENT, AccountStatus.ACTIVE, "hash",
				false, Instant.EPOCH);
	}
}
