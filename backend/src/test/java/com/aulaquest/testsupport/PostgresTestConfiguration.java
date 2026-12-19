package com.aulaquest.testsupport;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Un solo PostgreSQL por corrida y una base por contexto de Spring.
 *
 * <p>La imagen es la de {@code compose.yaml}. El directorio de datos en memoria y {@code fsync}
 * apagado no son los del despliegue: sobrevivir a un corte de luz no le importa a un test y no cambia
 * locks, aislamiento ni SQL.
 */
@TestConfiguration(proxyBeanMethods = false)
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
