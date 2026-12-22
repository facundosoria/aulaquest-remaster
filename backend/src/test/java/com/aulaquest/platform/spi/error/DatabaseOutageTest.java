package com.aulaquest.platform.spi.error;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;

import org.hibernate.exception.GenericJDBCException;
import org.hibernate.exception.JDBCConnectionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.TransactionSystemException;

import static org.assertj.core.api.Assertions.assertThat;

class DatabaseOutageTest {

	/** Como llega de verdad: la de la base, envuelta por Hibernate y por Spring. */
	private static Exception wrapped(String state) {
		return new JpaSystemException(new GenericJDBCException("falla", new SQLException("falla", state)));
	}

	@ParameterizedTest
	@ValueSource(strings = {"08006", "08001", "53300", "53100", "57P01", "57014", "58030", "25P03"})
	void sin_conexion_cortada_o_sin_tiempo_es_infraestructura(String state) {
		assertThat(DatabaseOutage.causedBy(wrapped(state))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {"42P01", "42601", "23505", "22001", "40001", "25000", "0A000", "XX000"})
	void un_error_de_sql_o_de_datos_no_lo_es(String state) {
		assertThat(DatabaseOutage.causedBy(wrapped(state))).isFalse();
	}

	@Test
	void el_pool_agotado_y_un_rollback_que_falla_tambien_lo_son() {
		assertThat(DatabaseOutage.causedBy(new JDBCConnectionException("pool", new SQLTransientConnectionException("pool")))).isTrue();
		TransactionSystemException rollback = new TransactionSystemException("rollback", new SQLException("cerrada"));
		assertThat(DatabaseOutage.causedBy(rollback)).isFalse();
		rollback.initApplicationException(wrapped("57P01"));
		assertThat(DatabaseOutage.causedBy(rollback)).isTrue();
	}

	@Test
	void un_error_de_programacion_no_lo_es() {
		assertThat(DatabaseOutage.causedBy(new IllegalStateException("bug"))).isFalse();
		assertThat(DatabaseOutage.causedBy(new InvalidDataAccessApiUsageException("mal uso"))).isFalse();
		assertThat(DatabaseOutage.causedBy(
				new InvalidDataAccessResourceUsageException("sql", new GenericJDBCException("x", new SQLException("x"))))).isFalse();
	}
}
