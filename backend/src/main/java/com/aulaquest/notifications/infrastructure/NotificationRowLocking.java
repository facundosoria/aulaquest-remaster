package com.aulaquest.notifications.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.notifications.domain.Notification;
import com.aulaquest.notifications.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si ya estaba
 * cargada en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y
 * {@code refresh} la pisa con lo que hay en la base. Como {@code community.CommunityRowLocking}.
 */
@Component
class NotificationRowLocking implements RowLocks {

	private final NotificationRepository notifications;
	private final EntityManager entityManager;

	NotificationRowLocking(NotificationRepository notifications, EntityManager entityManager) {
		this.notifications = notifications;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Notification> lockOwn(UUID notificationId, UUID recipientId) {
		return notifications.findForUpdateByIdAndRecipientId(notificationId, recipientId).map(this::reread);
	}

	@Override
	public List<Notification> lockUnreadOf(UUID recipientId, int limit) {
		List<Notification> locked = notifications.findUnreadForUpdate(recipientId, PageRequest.of(0, limit));
		locked.forEach(this::reread);
		return locked;
	}

	private Notification reread(Notification locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
