package com.aulaquest.courses.domain;

import com.aulaquest.courses.domain.rules.EnrollmentRules;

/** Por qué no salió la última invitación pedida para una fila. Ninguno dice nada de la cuenta de la persona. */
public enum NotSentReason {
	/** La cohorte dejó de estar activa. */
	NOT_ACTIVE,
	/** La inscripción está fuera de fecha. */
	CLOSED,
	/** No quedan lugares. */
	FULL,
	/** Ya recibió varios correos hace poco: se puede volver a pedir más tarde. */
	RECENTLY_SENT;

	public static NotSentReason of(EnrollmentRules.Closed closed) {
		return switch (closed) {
			case NOT_ACTIVE -> NOT_ACTIVE;
			case CLOSED -> CLOSED;
			case FULL -> FULL;
		};
	}
}
