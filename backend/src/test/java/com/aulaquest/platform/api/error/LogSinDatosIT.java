package com.aulaquest.platform.api.error;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.testsupport.IntegrationTest;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** La configuración de la aplicación real que deja afuera del log lo que escriben el driver y Tomcat. */
@IntegrationTest
class LogSinDatosIT {

	private final EntityManager database;
	private final TransactionTemplate transaction;

	@LocalServerPort
	private int port;

	@Autowired
	LogSinDatosIT(EntityManager database, TransactionTemplate transaction) {
		this.database = database;
		this.transaction = transaction;
	}

	@Test
	void un_choque_deja_la_restriccion_y_no_los_valores_aunque_se_atrape() {
		ListAppender<ILoggingEvent> log = listen("org.hibernate.orm.jdbc.error");

		Throwable failure = catchThrowable(() -> transaction.executeWithoutResult(status -> {
			run("create temporary table demo_choque (email text constraint demo_choque_email_key unique) on commit drop");
			run("insert into demo_choque values ('MARCA@demo.test')");
			run("insert into demo_choque values ('MARCA@demo.test')");
		}));
		stop(log, "org.hibernate.orm.jdbc.error");

		// Lo que usan los UniqueKeys de los módulos para saber qué chocó.
		assertThat(failure).isInstanceOfSatisfying(ConstraintViolationException.class,
				violation -> assertThat(violation.getConstraintName()).isEqualTo("demo_choque_email_key"));
		// La traza entera: es lo que escribiría handleOther, o cualquiera que registre la excepción. El SQL de este
		// test lleva el correo escrito; en la aplicación va con "?", así que se mira el "Detail" y no la marca sola.
		assertThat(failure).hasStackTraceContaining("demo_choque_email_key");
		assertThat(failure.getCause().getMessage()).doesNotContain("MARCA", "Detail");
		assertThat(text(log)).anySatisfy(line -> assertThat(line).contains("demo_choque_email_key"))
				.allSatisfy(line -> assertThat(line).doesNotContain("Detail", "=(MARCA"));
	}

	@Test
	void tomcat_no_copia_al_log_lo_que_no_pudo_leer() throws IOException {
		// Más detalle que en producción en los paquetes de arriba: si a un logger le falta su nivel propio, se ve. Y
		// Tomcat baja a DEBUG las repeticiones, así que en INFO un pedido anterior taparía este.
		Logger tomcat = (Logger) LoggerFactory.getLogger("org.apache");
		Level before = tomcat.getLevel();
		ListAppender<ILoggingEvent> log = listen("org.apache");
		tomcat.setLevel(Level.DEBUG);
		try {
			// Content-Length menor que el cuerpo: lo que sobra se lee como el pedido siguiente.
			assertThat(send("GET /api/v1/version HTTP/1.1\r\nHost: localhost\r\nContent-Length: 2\r\n\r\n"
					+ "{}MARCAsobrante\"clave} ]\r\n\r\n")).contains("200", "400");
			send("GET /api/v1/version HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
					+ "Cookie: MARCA cookie=1\r\n\r\n");
		} finally {
			tomcat.setLevel(before);
			stop(log, "org.apache");
		}

		assertThat(text(log)).allSatisfy(line -> assertThat(line).doesNotContain("MARCA"));
	}

	/** Con un pedido de verdad: que el manejador esté conectado, y no solo que haga lo suyo. */
	@Test
	void un_parametro_ilegible_es_400_y_su_valor_no_llega_al_log() throws IOException {
		ListAppender<ILoggingEvent> log = listen(Logger.ROOT_LOGGER_NAME);
		try {
			assertThat(send("GET /actuator/health?continue&q=MARCA%zz HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"))
					.startsWith("HTTP/1.1 400");
		} finally {
			stop(log, Logger.ROOT_LOGGER_NAME);
		}

		assertThat(text(log)).anySatisfy(line -> assertThat(line).startsWith("Parámetro ilegible"))
				.allSatisfy(line -> assertThat(line).doesNotContain("MARCA"));
	}

	private void run(String sql) {
		database.createNativeQuery(sql).executeUpdate();
	}

	private String send(String request) throws IOException {
		try (Socket socket = new Socket("127.0.0.1", port)) {
			socket.setSoTimeout(10_000);
			socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
			return new String(socket.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
		}
	}

	private static ListAppender<ILoggingEvent> listen(String name) {
		ListAppender<ILoggingEvent> log = new ListAppender<>();
		log.start();
		((Logger) LoggerFactory.getLogger(name)).addAppender(log);
		return log;
	}

	private static void stop(ListAppender<ILoggingEvent> log, String name) {
		((Logger) LoggerFactory.getLogger(name)).detachAppender(log);
	}

	/** Cada línea como sale: el mensaje y, si la hay, la traza. */
	private static List<String> text(ListAppender<ILoggingEvent> log) {
		return List.copyOf(log.list).stream()
				.map(line -> line.getFormattedMessage() + (line.getThrowableProxy() == null ? ""
						: ThrowableProxyUtil.asString(line.getThrowableProxy())))
				.toList();
	}
}
