package com.aulaquest.grader.worker;

import java.time.Duration;

/** La espera después de una falla: se duplica con cada una seguida, hasta un tope. */
final class Backoff {

	static final Duration FIRST = Duration.ofSeconds(1);
	static final Duration MAX = Duration.ofSeconds(60);

	private Duration next = FIRST;

	Duration next() {
		Duration current = next;
		Duration doubled = next.multipliedBy(2);
		next = doubled.compareTo(MAX) > 0 ? MAX : doubled;
		return current;
	}

	void reset() {
		next = FIRST;
	}
}
