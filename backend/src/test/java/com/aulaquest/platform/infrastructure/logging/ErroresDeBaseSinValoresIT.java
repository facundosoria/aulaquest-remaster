package com.aulaquest.platform.infrastructure.logging;

import java.sql.DriverManager;

import com.aulaquest.testsupport.HeardLog;
import com.aulaquest.testsupport.IntegrationTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Con la aplicación real: un valor canario que la base cita en su mensaje no llega a ninguna línea del log. */
@IntegrationTest
class ErroresDeBaseSinValoresIT {

	private final EntityManager database;
	private final TransactionTemplate transaction;

	@Autowired
	ErroresDeBaseSinValoresIT(EntityManager database, TransactionTemplate transaction) {
		this.database = database;
		this.transaction = transaction;
	}

	@Test
	void un_dato_invalido_deja_la_clase_y_el_sqlstate_y_no_su_valor() {
		try (HeardLog log = new HeardLog()) {
			// PostgreSQL contesta: invalid input syntax for type integer: "…"
			Throwable failure = fail("select cast(cast(:value as text) as integer)", "CANARIO-dato");
			assertThat(failure).hasStackTraceContaining("CANARIO-dato");
			// Como lo registra un barrido, con la excepción entera y con la de más abajo suelta.
			LoggerFactory.getLogger(getClass()).error("barrido {}", "uno", failure);
			LoggerFactory.getLogger(getClass()).error("causa: {} y sigue {}", failure.getCause(), "dos");

			assertThat(log.text()).doesNotContain("CANARIO-dato")
					.contains("barrido uno", "[SQLSTATE 22P02]", "org.postgresql.util.PSQLException",
							"org.hibernate.exception.DataException", "SQLState: 22P02", DatabaseLogRedaction.OMITTED);
		}
	}

	@Test
	void de_una_restriccion_queda_el_nombre_tambien_en_la_traza() {
		try (HeardLog log = new HeardLog()) {
			Throwable failure = catchThrowable(() -> transaction.executeWithoutResult(status -> {
				run("create temporary table demo_canario (email text constraint demo_canario_email_key unique) "
						+ "on commit drop");
				for (int i = 0; i < 2; i++) {
					database.createNativeQuery("insert into demo_canario values (:value)")
							.setParameter("value", "CANARIO-choque").executeUpdate();
				}
			}));
			LoggerFactory.getLogger(getClass()).error("choque", failure);

			assertThat(log.text()).doesNotContain("CANARIO-choque").contains(
					"[restricción demo_canario_email_key]",
					"duplicate key value violates unique constraint \"demo_canario_email_key\"");
		}
	}

	@Test
	void una_excepcion_suprimida_tambien_se_limpia() {
		try (HeardLog log = new HeardLog()) {
			RuntimeException cleanup = new IllegalStateException("fallo al cerrar");
			cleanup.addSuppressed(fail("select cast(cast(:value as text) as integer)", "CANARIO-suprimido"));
			LoggerFactory.getLogger(getClass()).error("al cerrar", cleanup);

			assertThat(log.text()).doesNotContain("CANARIO-suprimido").contains("al cerrar", "[SQLSTATE 22P02]");
		}
	}

	/** Lo que pasa con una migración que falla: Spring copia el mensaje de la excepción al texto de su aviso. */
	@Test
	void el_aviso_de_spring_al_fallar_el_arranque_no_sale() {
		try (HeardLog log = new HeardLog(); var context = new AnnotationConfigServletWebServerApplicationContext()) {
			context.addBeanFactoryPostProcessor(factory -> {
				throw new IllegalStateException("ERROR: invalid input syntax for type integer: \"CANARIO-arranque\"");
			});

			assertThat(catchThrowable(context::refresh)).hasMessageContaining("CANARIO-arranque");
			assertThat(log.text()).doesNotContain("CANARIO-arranque");
		}
	}

	@Test
	void de_una_conexion_rechazada_queda_el_texto() {
		try (HeardLog log = new HeardLog()) {
			Throwable failure = catchThrowable(() -> DriverManager.getConnection("jdbc:postgresql://localhost:1/nada"));
			LoggerFactory.getLogger(getClass()).error("sin base", failure);

			assertThat(log.text()).contains("Connection to localhost:1 refused.");
		}
	}

	@Test
	void solo_local_como_unico_perfil_queda_sin_filtro() {
		assertThat(applies("local")).isFalse();
		assertThat(applies("prod", "local")).isTrue();
		assertThat(applies("local", "prod")).isTrue();
		assertThat(applies("prod")).isTrue();
		assertThat(applies()).isTrue();
	}

	private static boolean applies(String... profiles) {
		MockEnvironment environment = new MockEnvironment();
		environment.setActiveProfiles(profiles);
		return DatabaseLogRedactionListener.applies(environment);
	}

	private Throwable fail(String sql, String value) {
		return catchThrowable(() -> transaction.executeWithoutResult(
				status -> database.createNativeQuery(sql).setParameter("value", value).getSingleResult()));
	}

	private void run(String sql) {
		database.createNativeQuery(sql).executeUpdate();
	}
}
