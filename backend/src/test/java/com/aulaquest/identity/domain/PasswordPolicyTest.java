package com.aulaquest.identity.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {

	@Test
	void una_clave_larga_y_poco_comun_se_acepta_sin_pedirle_simbolos_ni_mayusculas() {
		assertThat(PasswordPolicy.problemWith("mate amargo y bizcochos")).isEmpty();
	}

	@Test
	void con_menos_de_doce_caracteres_se_rechaza() {
		assertThat(PasswordPolicy.problemWith("once-letras")).isPresent();
		assertThat(PasswordPolicy.problemWith("doce-letras!")).isEmpty();
	}

	@Test
	void con_mas_de_72_bytes_se_rechaza_porque_bcrypt_ignoraria_el_resto() {
		assertThat(PasswordPolicy.problemWith("a".repeat(72))).isEmpty();
		assertThat(PasswordPolicy.problemWith("a".repeat(73))).isPresent();
		// 37 letras con tilde son 37 caracteres pero 74 bytes.
		assertThat(PasswordPolicy.problemWith("á".repeat(37))).isPresent();
	}

	@Test
	void una_clave_de_la_lista_de_comunes_se_rechaza_aunque_cambie_las_mayusculas() {
		assertThat(PasswordPolicy.problemWith("Password1234")).isPresent();
	}
}
