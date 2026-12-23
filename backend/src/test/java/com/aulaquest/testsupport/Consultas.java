package com.aulaquest.testsupport;

import java.util.concurrent.atomic.AtomicLong;

import org.hibernate.resource.jdbc.spi.StatementInspector;

/**
 * Cuántas consultas de Hibernate hace algo. Es la única forma de contarlas en un test: las estadísticas de la
 * {@code SessionFactory} son de toda la aplicación y suman las de las tareas programadas, que corren cuando les toca.
 *
 * <p>Se cuentan las del hilo que mide y las de los hilos que atienden HTTP ({@code http-}), o sea lo que se llama
 * directo y lo que hacen los pedidos del test. Los tests de integración corren de a uno, así que no hay pedidos
 * ajenos. Lo registra {@code application-test.yml}.
 */
public class Consultas implements StatementInspector {

	private static final AtomicLong CUENTA = new AtomicLong();
	private static volatile Thread midiendo;

	@Override
	public String inspect(String sql) {
		Thread quienMide = midiendo;
		Thread actual = Thread.currentThread();
		if (quienMide != null && (actual == quienMide || actual.getName().startsWith("http-"))) {
			CUENTA.incrementAndGet();
		}
		return sql;
	}

	public static synchronized long de(Runnable accion) {
		CUENTA.set(0);
		midiendo = Thread.currentThread();
		try {
			accion.run();
			return CUENTA.get();
		} finally {
			midiendo = null;
		}
	}
}
