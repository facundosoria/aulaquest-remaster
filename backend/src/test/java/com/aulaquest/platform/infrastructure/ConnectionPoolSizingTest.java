package com.aulaquest.platform.infrastructure;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El bloqueo mutuo por conexiones es imposible mientras el pool cubra a todos los hilos que pueden tener una y
 * esperar otra ({@code PLAN.md} §11 n.º 220). Se lee {@code application.yml}, que es lo que se despliega, y el
 * perfil local, que no puede cambiarlo a escondidas.
 */
class ConnectionPoolSizingTest {

	/** Conexiones que un hilo llega a tener a la vez: la del pedido y la del oyente posterior al commit. */
	private static final int DEPTH = 2;
	/** El envío de correo corre en hilos aparte y toma de a una: no traba a nadie, pero ocupa. */
	private static final int MAIL_RESERVE = 5;
	/** {@code max_connections} por defecto de PostgreSQL, menos lo que se deja para administrar y respaldar. */
	private static final int DATABASE_BUDGET = 100 - 30;

	@Test
	void el_pool_alcanza_para_todos_los_hilos_que_atienden_pedidos() throws IOException {
		PropertySource<?> base = load("application.yml");

		int threads = number(base, "server.tomcat.threads.max", null);
		int pool = number(base, "spring.datasource.hikari.maximum-pool-size", null);
		int scheduled = number(base, "spring.task.scheduling.pool.size", 1);

		assertThat(pool).isGreaterThanOrEqualTo(threads * (DEPTH - 1) + scheduled * DEPTH + MAIL_RESERVE + 1);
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
