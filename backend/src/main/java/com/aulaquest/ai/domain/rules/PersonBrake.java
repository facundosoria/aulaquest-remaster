package com.aulaquest.ai.domain.rules;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * El freno por persona, en memoria: una sola llamada en curso por persona, y con {@code maxFailures} fallas dentro
 * de {@code window} no entra otra hasta que la más vieja sale de la ventana. No toca el cupo: solo frena.
 *
 * <p>Acotado: recuerda las fallas de hasta {@code maxPeople} personas (se olvida la que hace más que no se mira) y
 * de cada una, las últimas {@code maxFailures}. Las llamadas en curso están acotadas por los pedidos en curso.
 *
 * @param <K> cómo se identifica a una persona
 */
public final class PersonBrake<K> {

	private final Clock clock;
	private final int maxFailures;
	private final Duration window;
	private final Set<K> inFlight = new HashSet<>();
	private final Map<K, Deque<Instant>> failures;

	public PersonBrake(Clock clock, int maxFailures, Duration window, int maxPeople) {
		this.clock = Objects.requireNonNull(clock);
		this.window = Objects.requireNonNull(window);
		if (maxFailures < 1 || !window.isPositive() || maxPeople < 1) {
			throw new IllegalArgumentException("Configuración del freno por persona fuera de rango");
		}
		this.maxFailures = maxFailures;
		this.failures = new LinkedHashMap<>(16, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<K, Deque<Instant>> eldest) {
				return size() > maxPeople;
			}
		};
	}

	/** @return {@code false} si ya tiene una llamada en curso; si no, hay que terminar con {@link #leave} */
	public synchronized boolean enter(K person) {
		return inFlight.add(person);
	}

	public synchronized void leave(K person) {
		inFlight.remove(person);
	}

	/** @return cuánto le falta para poder pedir de nuevo, o vacío si puede */
	public synchronized Optional<Duration> blockedFor(K person) {
		Deque<Instant> own = failures.get(person);
		if (own == null) {
			return Optional.empty();
		}
		Instant now = clock.instant();
		while (!own.isEmpty() && !own.getFirst().plus(window).isAfter(now)) {
			own.removeFirst();
		}
		if (own.isEmpty()) {
			failures.remove(person);
		}
		return own.size() < maxFailures
				? Optional.empty()
				: Optional.of(Duration.between(now, own.getFirst().plus(window)));
	}

	public synchronized void failed(K person) {
		Deque<Instant> own = failures.computeIfAbsent(person, ignored -> new ArrayDeque<>());
		own.addLast(clock.instant());
		if (own.size() > maxFailures) {
			own.removeFirst();
		}
	}
}
