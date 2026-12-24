package com.aulaquest.grading.domain.rules;

import java.time.Instant;

/**
 * El tope de avisos <b>en total</b> cada {@link WarningThrottle#EVERY}, sean de quien sean: el freno por worker
 * ({@link WarningThrottle}) se saltea cambiando de nombre. Pasado el tope sale una sola línea que dice que hay más, y
 * nada hasta la ventana siguiente. Vive en memoria.
 */
public final class WarningBudget {

	public static final int MAX_PER_WINDOW = 20;

	public enum Line {
		/** El aviso de ese worker. */
		WARN,
		/** La única línea que dice que hay más. */
		MORE,
		NOTHING
	}

	private Instant windowStart;
	private int used;

	public synchronized Line take(Instant now) {
		if (windowStart == null || !now.isBefore(windowStart.plus(WarningThrottle.EVERY))) {
			windowStart = now;
			used = 0;
		}
		if (used > MAX_PER_WINDOW) {
			return Line.NOTHING;
		}
		used++;
		return used <= MAX_PER_WINDOW ? Line.WARN : Line.MORE;
	}
}
