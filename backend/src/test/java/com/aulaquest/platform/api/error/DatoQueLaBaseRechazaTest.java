package com.aulaquest.platform.api.error;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.DataException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;

/** La red de seguridad: un dato que la base no puede guardar (SQLSTATE 22) no es un choque. */
class DatoQueLaBaseRechazaTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@Test
	void un_dato_invalido_es_400_y_un_choque_sigue_siendo_409() {
		for (String state : new String[] { "22021", "22008", "22003", "22001" }) {
			assertThat(handler.handleDataIntegrity(new DataIntegrityViolationException("x",
					new DataException("x", new SQLException("x", state)))).getStatus()).as(state).isEqualTo(400);
		}
		assertThat(handler.handleDataIntegrity(new DataIntegrityViolationException("x",
				new ConstraintViolationException("x", new SQLException("x", "23505"), "clave"))).getStatus())
				.isEqualTo(409);
		assertThat(handler.handleDataIntegrity(new DataIntegrityViolationException("sin causa")).getStatus())
				.isEqualTo(409);
	}
}
