package com.aulaquest.testsupport;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.OrganizationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Un solo PostgreSQL por corrida y una base por contexto de Spring.
 *
 * <p>Es la única configuración de test, para que el contexto de Spring siga siendo uno solo. Acá va lo que
 * usan todos; los beans de prueba de un módulo van en su carpeta ({@code <modulo>.<Modulo>TestBeans}) y
 * {@link ModuleTestBeans} los trae.
 *
 * <p>La imagen es la de {@code compose.yaml}. El directorio de datos en memoria y {@code fsync}
 * apagado no son los del despliegue: sobrevivir a un corte de luz no le importa a un test y no cambia
 * locks, aislamiento ni SQL.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(ModuleTestBeans.class)
public class PostgresTestConfiguration {

	static {
		// Igual que AulaQuestApplication.main: la zona que elige Windows no existe en la imagen.
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

	private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse("pgvector/pgvector:0.8.7-pg18-trixie").asCompatibleSubstituteFor("postgres"))
			.withTmpFs(Map.of("/var/lib/postgresql", "rw"))
			.withCommand("postgres", "-c", "fsync=off", "-c", "synchronous_commit=off",
					"-c", "full_page_writes=off", "-c", "max_connections=300", "-c", "timezone=UTC");

	private static final AtomicInteger DATABASES = new AtomicInteger();

	/**
	 * Se evalúa una vez por contexto. Es un bean de conexión y no una propiedad dinámica para que el
	 * {@code DataSource} no pueda armarse sin él: así ningún test termina migrando la base local.
	 */
	@Bean
	JdbcConnectionDetails databaseOfThisContext() {
		POSTGRES.start();
		String database = "aulaquest_it_" + DATABASES.incrementAndGet();
		createDatabase(database);
		String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + database);
		return new JdbcConnectionDetails() {
			@Override
			public String getUsername() {
				return POSTGRES.getUsername();
			}

			@Override
			public String getPassword() {
				return POSTGRES.getPassword();
			}

			@Override
			public String getJdbcUrl() {
				return url;
			}
		};
	}

	/** Lo único que los tests comparten además de la base: cómo conseguir una organización con usuarios. */
	@Bean
	TestOrganizations testOrganizations(OrganizationService organizations, AccountService accounts,
			ObjectProvider<RestTestClient> http, ObjectProvider<JdbcTemplate> jdbc) {
		return new TestOrganizations(organizations, accounts, http, jdbc);
	}

	/** En los tests ningún correo sale: quedan acá, para leer el código o el enlace que llevan. */
	@Bean
	SentMails sentMails() {
		return new SentMails();
	}

	/**
	 * Quien corre el envío inmediato de la bandeja de salida del correo: en los tests, en el mismo hilo, para que el
	 * correo ya esté en {@link SentMails} cuando vuelve el pedido que lo causó.
	 */
	@Bean(name = "mailExecutor")
	Executor mailExecutor() {
		return Runnable::run;
	}

	/** Las tareas programadas quedan registradas y no se disparan solas: el test que las necesita las corre. */
	@Bean
	TaskScheduler taskScheduler() {
		return new TareasQuietas();
	}

	private static void createDatabase(String database) {
		try (Connection admin = DriverManager.getConnection(
				POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
				Statement sql = admin.createStatement()) {
			sql.execute("CREATE DATABASE " + database);
		} catch (SQLException e) {
			throw new IllegalStateException("No se pudo crear la base " + database, e);
		}
	}
}
