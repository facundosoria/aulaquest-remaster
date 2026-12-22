package com.aulaquest.ai.domain.rules;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;

/**
 * El cortacircuitos de un proveedor, en memoria. Cerrado, mira los resultados de las últimas llamadas (10, o
 * {@code minCalls} si es más, como el viejo: {@code ProviderBreakers.java:22} y {@code :57}): con {@code minCalls}
 * o más y la tasa de fallas en {@code failureRate} o más, se abre. Abierto, nadie pasa durante {@code openWait};
 * después deja pasar una sola de prueba: si anda se cierra, si falla vuelve a abrirse. Una prueba que nunca
 * informa su resultado se da por perdida a los {@code openWait} y deja pasar otra.
 *
 * <p>Una llamada puede terminar además en <b>neutro</b> (la falla fue del pedido y no del proveedor): no cuenta, y
 * si era la de prueba no cierra ni vuelve a abrir; deja el lugar libre para otra.
 *
 * <p>Quien pasa recibe un {@link Permit} y con él informa cómo le fue. Lo que informa una llamada que empezó
 * antes del último cambio de estado no cuenta.
 */
public final class Breaker {

	private static final int MIN_WINDOW = 10;

	private enum State {
		CLOSED, OPEN, HALF_OPEN
	}

	private final Clock clock;
	private final int minCalls;
	private final int failureRate;
	private final Duration openWait;
	/** {@code true} por cada falla. */
	private final Deque<Boolean> window = new ArrayDeque<>();

	private State state = State.CLOSED;
	/** Cuándo se abrió o, a prueba, cuándo salió la de prueba. */
	private Instant since;
	private long generation;

	public Breaker(Clock clock, int minCalls, int failureRate, Duration openWait) {
		this.clock = Objects.requireNonNull(clock);
		this.openWait = Objects.requireNonNull(openWait);
		if (minCalls < 1 || failureRate < 1 || failureRate > 100 || openWait.isNegative()) {
			throw new IllegalArgumentException("Configuración del cortacircuitos fuera de rango");
		}
		this.minCalls = minCalls;
		this.failureRate = failureRate;
	}

	/** El permiso para una llamada. Se informa una vez. */
	public final class Permit {
		private final long issued;

		private Permit(long issued) {
			this.issued = issued;
		}

		public void success() {
			record(issued, false);
		}

		public void failure() {
			record(issued, true);
		}

		public void neutral() {
			release(issued);
		}
	}

	/** @return vacío si está abierto: se responde "no disponible" sin intentar */
	public synchronized Optional<Permit> tryAcquire() {
		if (state != State.CLOSED) {
			Instant now = clock.instant();
			if (now.isBefore(since.plus(openWait))) {
				return Optional.empty();
			}
			state = State.HALF_OPEN;
			since = now;
			generation++;
		}
		return Optional.of(new Permit(generation));
	}

	private synchronized void release(long issued) {
		if (issued == generation && state == State.HALF_OPEN) {
			state = State.OPEN;
			// Ya cumplió la espera: el próximo que pida es la prueba.
			since = clock.instant().minus(openWait);
			generation++;
		}
	}

	private synchronized void record(long issued, boolean failed) {
		if (issued != generation) {
			return;
		}
		if (state == State.HALF_OPEN) {
			if (failed) {
				open();
			} else {
				state = State.CLOSED;
				window.clear();
				generation++;
			}
			return;
		}
		window.addLast(failed);
		if (window.size() > Math.max(MIN_WINDOW, minCalls)) {
			window.removeFirst();
		}
		long failures = window.stream().filter(Boolean::booleanValue).count();
		if (window.size() >= minCalls && failures * 100 >= (long) failureRate * window.size()) {
			open();
		}
	}

	private void open() {
		state = State.OPEN;
		since = clock.instant();
		window.clear();
		generation++;
	}
}
