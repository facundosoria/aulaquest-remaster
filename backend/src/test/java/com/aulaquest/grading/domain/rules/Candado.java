package com.aulaquest.grading.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;

/**
 * Para probar un {@code synchronized} sin depender de la suerte: con el candado del objeto tomado por este hilo, otro
 * que llama tiene que quedar esperando <b>ese</b> candado. Sin el {@code synchronized}, termina de largo. No alcanza con
 * verlo {@code BLOCKED}: un hilo nuevo también se bloquea un momento cargando clases.
 */
final class Candado {

	private Candado() {
	}

	static void haceEsperar(Object objeto, Runnable llamada) throws InterruptedException {
		ThreadMXBean hilos = ManagementFactory.getThreadMXBean();
		Thread otro = new Thread(llamada);
		boolean espera = false;
		synchronized (objeto) {
			otro.start();
			long limite = System.nanoTime() + 10_000_000_000L;
			while (!espera && otro.isAlive() && System.nanoTime() < limite) {
				ThreadInfo info = hilos.getThreadInfo(otro.threadId());
				espera = info != null && info.getLockOwnerId() == Thread.currentThread().threadId()
						&& info.getLockInfo().getIdentityHashCode() == System.identityHashCode(objeto);
				Thread.onSpinWait();
			}
			assertThat(espera).as("el otro hilo espera el candado del objeto").isTrue();
		}
		otro.join();
	}
}
