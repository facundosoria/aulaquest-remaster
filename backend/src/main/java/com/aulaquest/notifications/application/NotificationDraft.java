package com.aulaquest.notifications.application;

import java.util.Objects;
import java.util.UUID;

import com.aulaquest.notifications.domain.rules.NotificationKind;
import com.aulaquest.notifications.domain.rules.NotificationTexts.Text;

/**
 * Lo que un oyente le pide a {@link Inbox}: un aviso de ese tipo para esa cuenta. El enlace no se pide: sale del
 * tipo y de los ids ({@code NotificationLinks}).
 *
 * @param actorId quien causó el hecho, o {@code null} si lo hizo el sistema: no se avisa a quien se avisaría a sí
 *     mismo
 * @param referenceId el hecho (el desafío, el intento, el asiento, la respuesta...): con el destinatario y el tipo,
 *     es lo que hace que un mismo hecho no dé dos avisos
 * @param cohortId la cohorte, o {@code null} si el tipo de enlace no la usa
 * @param subjectId lo que el enlace abre además de la cohorte (el desafío, el intento, la publicación), o
 *     {@code null} si el tipo de enlace no lo usa
 * @param text el título y el cuerpo, armados por {@code NotificationTexts}
 */
public record NotificationDraft(NotificationKind kind, UUID recipientId, UUID actorId, UUID referenceId, UUID cohortId,
		UUID subjectId, Text text) {

	public NotificationDraft {
		Objects.requireNonNull(kind);
		Objects.requireNonNull(recipientId);
		Objects.requireNonNull(referenceId);
		Objects.requireNonNull(text);
	}
}
