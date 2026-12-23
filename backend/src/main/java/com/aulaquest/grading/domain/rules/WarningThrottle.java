package com.aulaquest.grading.domain.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Para que un aviso que se repite en cada pedido salga como mucho una vez cada {@link #EVERY} por worker. Recuerda hasta
 * {@value #MAX_WORKERS}: con más, olvida al que hace más que no pregunta, y ese vuelve a avisar. Vive en memoria.
 */
public final class WarningThrottle {

	public static final Duration EVERY = Duration.ofMinutes(10);
	public static final int MAX_WORKERS = 100;

	private final Map<String, Instant> warned = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Instant> eldest) {
			return size() > MAX_WORKERS;
		}
	};

	/** Si toca avisar de ese worker ahora; si toca, queda anotado. */
	public synchronized boolean due(String workerId, Instant now) {
		Instant last = warned.get(workerId);
		if (last != null && now.isBefore(last.plus(EVERY))) {
			return false;
		}
		warned.put(workerId, now);
		return true;
	}
}
