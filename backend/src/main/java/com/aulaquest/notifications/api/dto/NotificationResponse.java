package com.aulaquest.notifications.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.notifications.application.NotificationView;
import com.aulaquest.notifications.domain.rules.NotificationCategory;
import com.aulaquest.notifications.domain.rules.NotificationKind;

/**
 * Un aviso. {@code title} y {@code body} son texto plano: el cliente no los interpreta como HTML ni como
 * Markdown. {@code link} es una ruta del front o {@code null}.
 */
public record NotificationResponse(UUID id, NotificationKind kind, NotificationCategory category, String title,
		String body, String link, Instant createdAt, Instant readAt) {

	public static NotificationResponse of(NotificationView view) {
		return new NotificationResponse(view.id(), view.kind(), view.category(), view.title(), view.body(),
				view.link(), view.createdAt(), view.readAt());
	}
}
