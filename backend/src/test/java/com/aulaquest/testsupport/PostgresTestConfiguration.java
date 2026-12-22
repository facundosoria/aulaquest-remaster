package com.aulaquest.testsupport;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.community.PublicacionesIT;
import com.aulaquest.courses.ArchivoIT;
import com.aulaquest.courses.CohortesIT;
import com.aulaquest.economy.CuentasEconomiaIT;
import com.aulaquest.economy.EconomiaSpiIT;
import com.aulaquest.grading.FuentesDePrueba;
import com.aulaquest.identity.PermisosDeModulosIT;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.OrganizationService;
import com.aulaquest.market.CompraIT;
import com.aulaquest.notifications.AvisosIT;
import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Un solo PostgreSQL por corrida y una base por contexto de Spring.
 *
 * <p>Es la única configuración de test: un bean que haga falta en los tests de integración se
 * declara acá, para que el contexto de Spring siga siendo uno solo.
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

	/** Lo único que los tests comparten además de la base: cómo conseguir una organización con usuarios. */
	@Bean
	TestOrganizations testOrganizations(OrganizationService organizations, AccountService accounts,
			ObjectProvider<RestTestClient> http, ObjectProvider<JdbcTemplate> jdbc) {
		return new TestOrganizations(organizations, accounts, http, jdbc);
	}

	/**
	 * Un módulo de sonda que da un permiso al docente, para probar que los permisos de los módulos
	 * llegan a la sesión ({@code PermisosDeModulosIT}). Va acá y no anidado en su test: anidado
	 * sería una segunda configuración de contexto.
	 */
	@Bean
	PermissionGrants permisosDeLaSonda() {
		return new PermisosDeModulosIT.Sonda();
	}

	/**
	 * Registra los eventos de {@code courses} que llegan después del commit, como los recibiría otro
	 * módulo. Va acá por lo mismo que la sonda de permisos.
	 */
	@Bean
	CohortesIT.Oyente oyenteDeCursos() {
		return new CohortesIT.Oyente();
	}

	/**
	 * Una condición de archivo de {@code courses} como la que sumaría otro módulo; frena solo las
	 * cohortes que {@code ArchivoIT} le marca. Va acá por lo mismo que la sonda de permisos.
	 */
	@Bean
	ArchivoIT.Bloqueo bloqueoDeArchivo() {
		return new ArchivoIT.Bloqueo();
	}

	/** Un oyente de {@code StudentEnrolled} que falla, como el de otro módulo. Va acá por lo mismo que la sonda de permisos. */
	@Bean
	CuentasEconomiaIT.Saboteador saboteadorDeInscripciones() {
		return new CuentasEconomiaIT.Saboteador();
	}

	/** Registra los eventos de {@code economy} que llegan después del commit. Va acá por lo mismo que la sonda de permisos. */
	@Bean
	EconomiaSpiIT.Oyente oyenteDeEconomia() {
		return new EconomiaSpiIT.Oyente();
	}

	/**
	 * El contenido de prueba de {@code challenges}: teórico, {@code @Primary}, programable por desafío; lo
	 * que nadie programó va al contenido real. Va acá por lo mismo que la sonda de permisos.
	 */
	@Bean
	@Primary
	DesafiosIT.Contenido contenidoDePrueba(ObjectProvider<ChallengeContent> todos) {
		return new DesafiosIT.Contenido(todos);
	}

	/** Registra los eventos de {@code challenges} que llegan después del commit. Va acá por lo mismo que la sonda de permisos. */
	@Bean
	DesafiosIT.Oyente oyenteDeDesafios() {
		return new DesafiosIT.Oyente();
	}

	/** Registra los eventos de {@code market} que llegan después del commit. Va acá por lo mismo que la sonda de permisos. */
	@Bean
	CompraIT.Oyente oyenteDelMercado() {
		return new CompraIT.Oyente();
	}

	/** Registra los eventos de {@code community} que llegan después del commit. Va acá por lo mismo que la sonda de permisos. */
	@Bean
	PublicacionesIT.Oyente oyenteDeComunidad() {
		return new PublicacionesIT.Oyente();
	}

	/**
	 * El {@code GradingSources} de prueba de {@code grading} ({@code requester} {@code prueba}), programable por
	 * referencia; anota también los {@code GradingFinished}. Va acá por lo mismo que la sonda de permisos.
	 */
	@Bean
	FuentesDePrueba fuentesDeCorreccion() {
		return new FuentesDePrueba();
	}

	/**
	 * El {@code ChallengeDirectory} de las pruebas de {@code notifications}: da lo que el test le programó y lo demás lo
	 * pregunta al real; sirve para un desafío con un título que {@code challenges} no admitiría o para uno que falla.
	 * Va acá por lo mismo que la sonda de permisos.
	 */
	@Bean
	@Primary
	AvisosIT.Directorio directorioDeDesafiosDePrueba(ObjectProvider<ChallengeDirectory> todos) {
		return new AvisosIT.Directorio(todos);
	}

	/** En los tests ningún correo sale: quedan acá, para leer el código o el enlace que llevan. */
	@Bean
	SentMails sentMails() {
		return new SentMails();
	}

	/**
	 * La condición de apertura de prueba de {@code challenges}: deja abrir todo lo que nadie programó. Va acá por lo
	 * mismo que la sonda de permisos.
	 */
	@Bean
	com.aulaquest.challenges.CondicionAperturaIT.Condicion condicionDeApertura(JdbcTemplate jdbc) {
		return new com.aulaquest.challenges.CondicionAperturaIT.Condicion(jdbc);
	}

	/**
	 * Quien corre el envío inmediato de la bandeja de salida del correo: en los tests, en el mismo hilo, para que el
	 * correo ya esté en {@link SentMails} cuando vuelve el pedido que lo causó.
	 */
	@Bean(name = "mailExecutor")
	Executor mailExecutor() {
		return Runnable::run;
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
