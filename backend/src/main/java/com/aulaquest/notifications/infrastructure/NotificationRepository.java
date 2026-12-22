package com.aulaquest.notifications.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.notifications.domain.Notification;
import com.aulaquest.notifications.domain.port.Notifications;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface NotificationRepository extends Repository<Notification, UUID>, Notifications {

	/** Solo para {@link NotificationRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Notification> findForUpdateByIdAndRecipientId(UUID id, UUID recipientId);

	/** Solo para {@link NotificationRowLocking}. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select n from Notification n where n.recipientId = :recipientId and n.readAt is null order by n.id")
	List<Notification> findUnreadForUpdate(UUID recipientId, Pageable limit);
}
