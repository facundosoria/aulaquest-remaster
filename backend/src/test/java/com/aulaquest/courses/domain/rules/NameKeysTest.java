package com.aulaquest.courses.domain.rules;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class NameKeysTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"Inglés I          | ingles-i",
			"ingles-i          | ingles-i",
			"INGLES_I          | ingles-i",
			"  Inglés   I  	   | ingles-i",
			"inglés - _ i      | ingles-i",
			"Programación 2027 | programacion-2027",
			"Ñandú             | nandu",
			"Lógica – Álgebra  | logica-–-algebra",
			"-Física-          | fisica",
	})
	void la_clave_ignora_tildes_mayusculas_y_separadores(String name, String key) {
		assertThat(NameKeys.of(name)).isEqualTo(key);
	}

	@Test
	void nombres_que_se_leen_igual_chocan_y_los_distintos_no() {
		assertThat(NameKeys.of("Inglés I")).isEqualTo(NameKeys.of("ingles-i")).isEqualTo(NameKeys.of("INGLÉS_I"));
		assertThat(NameKeys.of("Inglés I")).isNotEqualTo(NameKeys.of("Inglés II"));
		assertThat(NameKeys.of("Inglés I")).isNotEqualTo(NameKeys.of("InglésI"));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   ", "-", "_ - _", "\t"})
	void sin_letras_ni_numeros_no_hay_clave(String name) {
		assertThat(NameKeys.of(name)).isNull();
	}
}
