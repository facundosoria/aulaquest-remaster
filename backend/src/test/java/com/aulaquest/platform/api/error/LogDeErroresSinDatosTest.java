package com.aulaquest.platform.api.error;

import java.sql.SQLException;
import java.util.List;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.DataException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que el manejador escribe de un choque o de un parámetro ilegible: nombres y códigos, nunca valores. */
class LogDeErroresSinDatosTest {

	private static final String DETALLE = "Key (email)=(MARCA@demo.test) already exists.";

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@Test
	void de_un_choque_quedan_la_restriccion_el_sqlstate_y_la_clase() {
		List<ILoggingEvent> log = logged(() -> handler.handleDataIntegrity(new DataIntegrityViolationException(DETALLE,
				new ConstraintViolationException(DETALLE, new SQLException(DETALLE, "23505"), "demo_email_key"))));

		assertThat(log).anySatisfy(line -> assertThat(line.getFormattedMessage())
				.startsWith("Violación de integridad")
				.contains("restriccion=demo_email_key", "sqlstate=23505", "causa=java.sql.SQLException"));
		assertSinDatos(log);
	}

	@Test
	void de_un_dato_que_la_base_rechaza_tampoco_quedan_valores() {
		List<ILoggingEvent> log = logged(() -> handler.handleDataIntegrity(new DataIntegrityViolationException(DETALLE,
				new DataException(DETALLE, new SQLException(DETALLE, "22007")))));

		assertThat(log).anySatisfy(line -> assertThat(line.getFormattedMessage()).startsWith("La base rechazó")
				.contains("sqlstate=22007"));
		assertSinDatos(log);
	}

	@Test
	void un_parametro_ilegible_es_400_y_no_deja_su_valor() {
		List<ILoggingEvent> log = logged(() -> assertThat(handler
				.handleUnreadableParameter(new InvalidParameterException("Parameter [q] with value [MARCA]"))
				.getStatusCode().value()).isEqualTo(400));

		assertThat(log).anySatisfy(line -> assertThat(line.getFormattedMessage()).startsWith("Parámetro ilegible"));
		assertSinDatos(log);
	}

	private static void assertSinDatos(List<ILoggingEvent> log) {
		// El logger es de todos los tests que corren en paralelo: las trazas ajenas no se miran.
		assertThat(log).allSatisfy(line -> assertThat(line.getFormattedMessage()).doesNotContain("MARCA"));
		assertThat(log).filteredOn(line -> line.getThrowableProxy() != null)
				.allSatisfy(line -> assertThat(line.getThrowableProxy().getMessage()).doesNotContain("MARCA"));
	}

	private static List<ILoggingEvent> logged(Runnable action) {
		Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
		ListAppender<ILoggingEvent> log = new ListAppender<>();
		log.start();
		logger.addAppender(log);
		try {
			action.run();
		} finally {
			logger.detachAppender(log);
		}
		return List.copyOf(log.list);
	}
}
