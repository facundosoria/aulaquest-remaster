package com.aulaquest.grader.container;

/**
 * Lo que dejó una corrida.
 *
 * @param exitCode    el del proceso principal; -1 si venció el plazo
 * @param stdout      la cola de la salida, hasta 64 KiB
 * @param stderr      ídem
 * @param truncated   alguna de las dos se cortó acá
 * @param outputBytes cuánta salida conservaba el registro del contenedor, entre las dos
 */
public record ContainerRun(Ending ending, int exitCode, String stdout, String stderr, boolean truncated,
		long outputBytes) {

	public enum Ending {
		EXITED, TIMED_OUT, OOM_KILLED
	}
}
