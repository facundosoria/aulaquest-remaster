package com.aulaquest.theoretical.application;

import java.time.Instant;
import java.util.UUID;

/** Una fila de la lista de pendientes. {@code studentName} es {@code null} si ya no cursa. */
public record PendingGrading(UUID attemptId, UUID challengeId, String challengeTitle, UUID studentId,
		String studentName, Instant submittedAt, int openQuestions, State state) {

	/** {@code UNPUBLISHED}: la nota está guardada y el intento sigue sin cerrarse. */
	public enum State {
		PENDING, UNPUBLISHED
	}
}
