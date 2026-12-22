package com.aulaquest.platform.infrastructure.persistence;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.autoconfigure.task.TaskSchedulingProperties;
import org.springframework.boot.tomcat.autoconfigure.TomcatServerProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * La aplicación no arranca si el pool de conexiones puede quedar trabado ({@code PLAN.md} §11 n.º 220). Un oyente
 * posterior al commit pide otra conexión sin soltar la del pedido: si todos los hilos tienen una y esperan la otra,
 * nadie avanza. Se miran los valores efectivos, vengan de {@code application.yml}, de un perfil o del entorno.
 */
@Component
public class ConnectionPoolSizing {

	/** Conexiones que un hilo llega a tener a la vez: la del pedido y la del oyente posterior al commit. */
	private static final int DEPTH = 2;
	/** El envío de correo corre en hilos aparte y toma de a una: no traba a nadie, pero ocupa. */
	private static final int MAIL_RESERVE = 5;
	/** El tamaño de Hikari cuando nadie lo fijó. */
	private static final int HIKARI_DEFAULT = 10;

	ConnectionPoolSizing(HikariDataSource dataSource, TomcatServerProperties tomcat, TaskSchedulingProperties scheduling,
			Environment environment) {
		if (environment.getProperty("spring.threads.virtual.enabled", Boolean.class, false)) {
			throw new IllegalStateException("spring.threads.virtual.enabled=true deja sin límite a "
					+ "server.tomcat.threads.max, y spring.datasource.hikari.maximum-pool-size no alcanza para eso.");
		}
		int threads = tomcat.getThreads().getMax();
		int pool = dataSource.getMaximumPoolSize() > 0 ? dataSource.getMaximumPoolSize() : HIKARI_DEFAULT;
		int minimum = minimumPool(threads, scheduling.getPool().getSize());
		if (pool < minimum) {
			throw new IllegalStateException("spring.datasource.hikari.maximum-pool-size=" + pool
					+ " no alcanza para server.tomcat.threads.max=" + threads + ": hacen falta al menos " + minimum
					+ " conexiones. Subí el pool o bajá los hilos.");
		}
	}

	/** El pool más chico con el que el bloqueo mutuo no puede pasar, con la reserva para el correo. */
	public static int minimumPool(int httpThreads, int scheduledThreads) {
		return httpThreads * (DEPTH - 1) + scheduledThreads * DEPTH + MAIL_RESERVE + 1;
	}
}
