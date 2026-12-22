package com.aulaquest.notifications.domain.port;

import java.util.List;

import com.aulaquest.notifications.domain.Notification;

/** Cómo entran avisos nuevos a la base. Solo {@code Inbox} lo usa. */
public interface NotificationWrites {

	/**
	 * Guarda todos ya, en tandas (un aviso por cada alumno de una cohorte entera no son tantas idas a la base como
	 * avisos), para que un único violado salga acá y no al confirmar.
	 */
	void insertAll(List<Notification> notifications);
}
