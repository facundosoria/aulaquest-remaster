package com.aulaquest.identity.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeyedHasherTest {

	private static final String CODE = "048213";

	@Test
	void sin_la_clave_el_hash_no_se_puede_recalcular() {
		KeyedHasher hasher = KeyedHasher.derivedFrom("clave-de-los-tests-que-no-es-un-secreto");

		// Un SHA-256 sin clave de seis dígitos se invierte probando el millón de valores.
		assertThat(hasher.hash(CODE)).hasSize(64).isNotEqualTo(SecretToken.hash(CODE));
		assertThat(hasher.hash(CODE))
				.isEqualTo(KeyedHasher.derivedFrom("clave-de-los-tests-que-no-es-un-secreto").hash(CODE))
				.isNotEqualTo(KeyedHasher.derivedFrom("otra-instalacion-con-otra-clave-distinta").hash(CODE));
	}

	@Test
	void una_clave_corta_no_se_acepta() {
		assertThatThrownBy(() -> new KeyedHasher(new byte[31])).isInstanceOf(IllegalArgumentException.class);
	}
}
