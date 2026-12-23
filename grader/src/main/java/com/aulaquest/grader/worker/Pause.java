package com.aulaquest.grader.worker;

import java.time.Duration;

/** Esperar sin demorar el apagado. Los tests anotan las esperas en vez de hacerlas. */
@FunctionalInterface
public interface Pause {

	/** @return {@code false} si el worker se está apagando: no hay que seguir */
	boolean await(Duration time);
}
