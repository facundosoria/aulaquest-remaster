package com.aulaquest.notifications.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.notifications.domain.Notification;
import com.aulaquest.notifications.domain.rules.NotificationCategory;
import com.aulaquest.notifications.domain.rules.NotificationKind;

/** Un aviso como lo ve su dueña. */
public record NotificationView(UUID id, NotificationKind kind, NotificationCategory category, String title,
		String body, String link, Instant createdAt, Instant readAt) {

	static NotificationView of(Notification notification) {
		return new NotificationView(notification.id(), notification.kind(), notification.kind().category(),
				notification.title(), notification.body(), notification.link(), notification.createdAt(),
				notification.readAt());
	}
}
