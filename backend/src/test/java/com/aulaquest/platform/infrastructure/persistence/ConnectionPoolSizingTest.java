package com.aulaquest.platform.infrastructure.persistence;

import java.io.IOException;
import java.util.List;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.task.TaskSchedulingProperties;
import org.springframework.boot.tomcat.autoconfigure.TomcatServerProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El bloqueo mutuo por conexiones es imposible mientras el pool cubra a todos los hilos que pueden tener una y
 * esperar otra ({@code PLAN.md} §11 n.º 220). Se lee {@code application.yml}, que es lo que se despliega, y el
 * perfil local, que no puede cambiarlo a escondidas.
 */
class ConnectionPoolSizingTest {

	/** {@code max_connections} por defecto de PostgreSQL, menos lo que se deja para administrar y respaldar. */
	private static final int DATABASE_BUDGET = 100 - 30;

	@Test
	void el_pool_alcanza_para_todos_los_hilos_que_atienden_pedidos() throws IOException {
		PropertySource<?> base = load("application.yml");

		int threads = number(base, "server.tomcat.threads.max", null);
		int pool = number(base, "spring.datasource.hikari.maximum-pool-size", null);
		int scheduled = number(base, "spring.task.scheduling.pool.size", 1);

		assertThat(pool).isGreaterThanOrEqualTo(ConnectionPoolSizing.minimumPool(threads, scheduled));
		assertThat(pool).isLessThanOrEqualTo(DATABASE_BUDGET);
		// Con hilos virtuales, server.tomcat.threads.max no limita nada y la cuenta de arriba no vale.
		assertThat(base.getProperty("spring.threads.virtual.enabled")).isNull();
	}

	@Test
	void el_perfil_local_no_cambia_esos_numeros() throws IOException {
		PropertySource<?> local = load("application-local.yml");

		assertThat(List.of("server.tomcat.threads.max", "spring.datasource.hikari.maximum-pool-size",
				"spring.threads.virtual.enabled", "spring.task.scheduling.pool.size"))
				.allSatisfy(key -> assertThat(local.getProperty(key)).as(key).isNull());
	}

	@Test
	void la_formula_cubre_a_cada_hilo_que_puede_esperar_una_segunda_conexion() {
		assertThat(ConnectionPoolSizing.minimumPool(40, 1)).isEqualTo(48);
	}

	@Test
	void la_aplicacion_no_arranca_si_el_pool_efectivo_no_alcanza() {
		assertThatThrownBy(() -> check(40, 47, new MockEnvironment()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("spring.datasource.hikari.maximum-pool-size=47")
				.hasMessageContaining("server.tomcat.threads.max=40")
				.hasMessageContaining("48");
		// Sin fijar, Hikari usa 10.
		assertThatThrownBy(() -> check(40, -1, new MockEnvironment())).hasMessageContaining("maximum-pool-size=10");
		assertThatThrownBy(() -> check(200, 50, new MockEnvironment())).hasMessageContaining("al menos 208");
		assertThatCode(() -> check(40, 48, new MockEnvironment())).doesNotThrowAnyException();
	}

	@Test
	void con_hilos_virtuales_no_arranca() {
		MockEnvironment virtual = new MockEnvironment().withProperty("spring.threads.virtual.enabled", "true");

		assertThatThrownBy(() -> check(40, 50, virtual)).hasMessageContaining("spring.threads.virtual.enabled");
	}

	private static void check(int threads, int pool, Environment environment) {
		try (HikariDataSource dataSource = new HikariDataSource()) {
			if (pool > 0) {
				dataSource.setMaximumPoolSize(pool);
			}
			TomcatServerProperties tomcat = new TomcatServerProperties();
			tomcat.getThreads().setMax(threads);
			new ConnectionPoolSizing(dataSource, tomcat, new TaskSchedulingProperties(), environment);
		}
	}

	private static PropertySource<?> load(String file) throws IOException {
		return new YamlPropertySourceLoader().load(file, new ClassPathResource(file)).getFirst();
	}

	private static int number(PropertySource<?> source, String key, Integer byDefault) {
		Object value = source.getProperty(key);
		if (value == null && byDefault != null) {
			return byDefault;
		}
		assertThat(value).as(key + " tiene que estar fijado").isNotNull();
		return Integer.parseInt(value.toString());
	}
}
