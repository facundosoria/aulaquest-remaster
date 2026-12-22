package com.aulaquest.roadmap.domain.rules;

import java.time.Instant;

/**
 * El estado de un nodo para un alumno, con esta precedencia ({@code plan.md}, "Contratos"): {@link #PASSED},
 * {@link #UNAVAILABLE}, {@link #CLOSED}, {@link #NOT_YET_OPEN}, {@link #LOCKED}, {@link #AVAILABLE}. Un nodo de
 * contenido solo es {@link #NOT_YET_OPEN}, {@link #LOCKED} o {@link #AVAILABLE}.
 *
 * <p>El estado de la sección está en {@link Section}: {@code NOT_YET_OPEN} antes que {@code LOCKED}, como el nodo.
 */
public enum NodeState {
	/** El alumno aprobó el desafío. */
	PASSED,
	/** El desafío está en borrador o archivado. */
	UNAVAILABLE,
	/** El desafío venció y el alumno no lo aprobó: abrirlo lo rechaza {@code challenges}. */
	CLOSED,
	/** No pasó la apertura de su sección o la suya. */
	NOT_YET_OPEN,
	/** No cumple la regla de su sección o la suya (o, en recuperación, tiene vidas). */
	LOCKED,
	/** Lo puede abrir. */
	AVAILABLE;

	/**
	 * Lo que decide el estado, ya calculado.
	 *
	 * @param content si es un nodo de contenido (sin desafío)
	 * @param passed si el alumno aprobó el desafío
	 * @param challengePublished si el desafío está publicado (ni borrador ni archivado)
	 * @param dueAt el vencimiento del desafío, o {@code null}
	 * @param opensAt la apertura más tardía de la sección y del nodo, o {@code null}
	 * @param unlocked si se cumplen la regla de la sección y la del nodo (y, en recuperación, no tiene vidas)
	 */
	public record Inputs(boolean content, boolean passed, boolean challengePublished, Instant dueAt, Instant opensAt,
			boolean unlocked) {
	}

	/** El estado de un nodo ahora. */
	public static NodeState of(Inputs inputs, Instant now) {
		if (!inputs.content()) {
			if (inputs.passed()) {
				return PASSED;
			}
			if (!inputs.challengePublished()) {
				return UNAVAILABLE;
			}
			if (inputs.dueAt() != null && !now.isBefore(inputs.dueAt())) {
				return CLOSED;
			}
		}
		if (notYetOpen(inputs.opensAt(), now)) {
			return NOT_YET_OPEN;
		}
		return inputs.unlocked() ? AVAILABLE : LOCKED;
	}

	/** Si una apertura todavía no llegó: en el instante de la apertura ya está abierto. */
	public static boolean notYetOpen(Instant opensAt, Instant now) {
		return opensAt != null && now.isBefore(opensAt);
	}

	/** La más tardía de dos aperturas, cualquiera {@code null}. */
	public static Instant later(Instant first, Instant second) {
		if (first == null) {
			return second;
		}
		return second == null || first.isAfter(second) ? first : second;
	}

	/** El estado de una sección para un alumno. */
	public enum Section {
		OPEN,
		NOT_YET_OPEN,
		LOCKED;

		/** {@code NOT_YET_OPEN} si su apertura no llegó; si no, {@code LOCKED} si no cumple su regla; si no, abierta. */
		public static Section of(Instant availableFrom, boolean ruleMet, Instant now) {
			if (notYetOpen(availableFrom, now)) {
				return NOT_YET_OPEN;
			}
			return ruleMet ? OPEN : LOCKED;
		}
	}
}
