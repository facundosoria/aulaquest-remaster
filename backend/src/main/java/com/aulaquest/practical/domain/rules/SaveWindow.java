package com.aulaquest.practical.domain.rules;

import java.time.Duration;
import java.time.Instant;

/**
 * El cupo de guardados de un intento: hasta 60 por hora (spec, "Espacio de trabajo del alumno"; criterio 15). El viejo
 * no tenía tope.
 *
 * <p>Es una ventana fija que el espacio de trabajo lleva en dos columnas ({@code save_window_start} y
 * {@code save_count}, {@code plan.md}, "Datos"): empieza con el primer guardado y dura una hora; el guardado 61 dentro
 * de la ventana se rechaza hasta que termina. Entre dos ventanas seguidas pueden entrar hasta 120 guardados en una
 * hora de reloj (60 al final de una y 60 al principio de la otra): acota el ritmo sostenido, no cada hora corrida.
 *
 * <p>Se decide con el espacio bloqueado y con la hora tomada después del bloqueo ({@code AGENTS.md}, "Cómo se
 * trabaja" n.º 10): acá llegan como datos.
 */
public final class SaveWindow {

	public static final int MAX_SAVES = 60;
	public static final Duration LENGTH = Duration.ofHours(1);

	private SaveWindow() {
	}

	/**
	 * @param allowed           si el guardado entra
	 * @param windowStart       la ventana que queda anotada
	 * @param count             los guardados de esa ventana, contando este si entró
	 * @param retryAfterSeconds con el cupo lleno, cuánto falta para que termine la ventana (1 o más); si no, 0
	 */
	public record Decision(boolean allowed, Instant windowStart, int count, long retryAfterSeconds) {
	}

	/**
	 * @param windowStart cuándo empezó la ventana anotada; {@code null} si el intento nunca guardó
	 * @param count       los guardados anotados en esa ventana
	 */
	public static Decision next(Instant windowStart, int count, Instant now) {
		if (windowStart == null || !now.isBefore(windowStart.plus(LENGTH))) {
			return new Decision(true, now, 1, 0);
		}
		if (count < MAX_SAVES) {
			return new Decision(true, windowStart, count + 1, 0);
		}
		// Hacia arriba: con medio segundo por delante se pide esperar uno, no cero.
		Duration left = Duration.between(now, windowStart.plus(LENGTH));
		long seconds = left.toSeconds() + (left.toNanosPart() > 0 ? 1 : 0);
		return new Decision(false, windowStart, count, Math.max(1, seconds));
	}
}
