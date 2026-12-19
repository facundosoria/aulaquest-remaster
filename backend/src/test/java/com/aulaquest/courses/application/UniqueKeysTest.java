package com.aulaquest.courses.application;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.DataException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Revisión de courses, H3: solo el choque contra el índice único que se nombra es "nombre en uso". Un
 * valor demasiado largo para su columna (lo que pasaba con una clave en hangul) u otro índice, no.
 */
class UniqueKeysTest {

	private static final String INDEX = "courses_course_base_name_key";

	@Test
	void reconoce_la_violacion_de_ese_indice() {
		assertThat(UniqueKeys.violated(wrapped(new ConstraintViolationException("duplicada", new SQLException(), INDEX)),
				INDEX)).isTrue();
	}

	@Test
	void otra_restriccion_o_un_valor_demasiado_largo_no_es_esa() {
		assertThat(UniqueKeys.violated(wrapped(new ConstraintViolationException("duplicada", new SQLException(),
				"courses_course_base_short_name_key")), INDEX)).isFalse();
		assertThat(UniqueKeys.violated(wrapped(new ConstraintViolationException("check", new SQLException(), null)),
				INDEX)).isFalse();
		assertThat(UniqueKeys.violated(wrapped(new DataException("value too long for type character varying(200)",
				new SQLException("value too long", "22001"))), INDEX)).isFalse();
		assertThat(UniqueKeys.violated(new DataIntegrityViolationException("sin causa"), INDEX)).isFalse();
	}

	private static DataIntegrityViolationException wrapped(Exception cause) {
		return new DataIntegrityViolationException("could not execute statement", cause);
	}
}
