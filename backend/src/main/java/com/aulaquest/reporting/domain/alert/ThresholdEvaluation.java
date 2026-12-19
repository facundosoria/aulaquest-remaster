package com.aulaquest.reporting.domain.alert;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Qué hacer con un umbral y una cohorte después de medir el indicador. Es la regla del sistema viejo
 * ({@code AlertEvaluationEngine.evaluate} y {@code AlertBreachTracker.ready}):
 *
 * <ul>
 *   <li>Fuera de rango y sin alerta abierta: se abre una, si ya pasó la duración (si la tiene).</li>
 *   <li>Fuera de rango con una abierta: se actualiza su valor, aunque la cuenta de la duración se haya
 *       reiniciado.</li>
 *   <li>Dentro del rango con una abierta: se cierra. Sin alerta, no pasa nada.</li>
 * </ul>
 *
 * <p>La duración se cuenta desde la primera vez que se vio fuera de rango (la ventana), con un minuto
 * de tolerancia: dos evaluaciones cada 15 minutos pueden quedar unos segundos por debajo. Si el
 * indicador vuelve al rango, la ventana se borra; si el umbral cambió desde que se abrió, empieza de
 * nuevo.
 */
public final class ThresholdEvaluation {

	/** Lo que una evaluación puede tardar de más respecto de la anterior. */
	public static final Duration TOLERANCE = Duration.ofMinutes(1);

	private ThresholdEvaluation() {
	}

	/** Qué pasa con la alerta. */
	public enum AlertChange {
		/** Abrir una nueva con este valor. */
		OPEN,
		/** Poner el valor nuevo en la abierta. */
		UPDATE,
		/** Cerrar la abierta: volvió al rango. */
		CLOSE,
		/** Fuera de rango, pero todavía no pasó la duración. */
		WAIT,
		NONE
	}

	/** Qué pasa con la ventana de la duración. */
	public enum WindowChange {
		/** Empieza (o vuelve a empezar) ahora, con la versión actual del umbral. */
		START,
		/** Se borra: el indicador volvió al rango o el umbral ya no pide duración. */
		CLEAR,
		KEEP
	}

	/**
	 * Desde cuándo el indicador está fuera de rango, y con qué versión del umbral se empezó a contar.
	 *
	 * @param thresholdUpdatedAt la última modificación del umbral cuando empezó la ventana
	 */
	public record Window(Instant since, Instant thresholdUpdatedAt) {

		public Window {
			Objects.requireNonNull(since);
			Objects.requireNonNull(thresholdUpdatedAt);
		}
	}

	public record Outcome(AlertChange alert, WindowChange window) {
	}

	/**
	 * @param settings el rango y la duración del umbral
	 * @param thresholdUpdatedAt la última modificación del umbral: si no es la de la ventana, la cuenta
	 *     vuelve a empezar
	 * @param value el valor medido
	 * @param alertOpen si ya hay una alerta abierta de este umbral para esta cohorte
	 * @param window la ventana guardada, si hay
	 */
	public static Outcome evaluate(ThresholdSettings settings, Instant thresholdUpdatedAt, BigDecimal value,
			boolean alertOpen, Optional<Window> window, Instant now) {
		boolean outOfRange = settings.outOfRange(value);
		if (!outOfRange) {
			return new Outcome(alertOpen ? AlertChange.CLOSE : AlertChange.NONE,
					window.isPresent() ? WindowChange.CLEAR : WindowChange.KEEP);
		}
		if (settings.durationMinutes() == null) {
			return new Outcome(alertOpen ? AlertChange.UPDATE : AlertChange.OPEN,
					window.isPresent() ? WindowChange.CLEAR : WindowChange.KEEP);
		}
		boolean restart = window.isEmpty() || !window.get().thresholdUpdatedAt().equals(thresholdUpdatedAt);
		Instant since = restart ? now : window.get().since();
		Instant due = since.plus(Duration.ofMinutes(settings.durationMinutes())).minus(TOLERANCE);
		AlertChange alert = alertOpen ? AlertChange.UPDATE : now.isBefore(due) ? AlertChange.WAIT : AlertChange.OPEN;
		return new Outcome(alert, restart ? WindowChange.START : WindowChange.KEEP);
	}
}
