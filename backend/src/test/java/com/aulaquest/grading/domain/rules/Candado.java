package com.aulaquest.grading.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Para probar un {@code synchronized} sin depender de la suerte: con el candado del objeto tomado por este hilo, otro
 * que llama tiene que quedar esperándolo. Sin el {@code synchronized}, termina de largo.
 */
final class Candado {

	private Candado() {
	}

	static void haceEsperar(Object objeto, Runnable llamada) throws InterruptedException {
		Thread otro = new Thread(llamada);
		synchronized (objeto) {
			otro.start();
			long limite = System.nanoTime() + 10_000_000_000L;
			while (otro.getState() != Thread.State.BLOCKED && otro.getState() != Thread.State.TERMINATED
					&& System.nanoTime() < limite) {
				Thread.onSpinWait();
			}
			assertThat(otro.getState()).isEqualTo(Thread.State.BLOCKED);
		}
		otro.join();
	}
}
