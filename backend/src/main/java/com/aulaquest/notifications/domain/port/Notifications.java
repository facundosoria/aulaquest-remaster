package com.aulaquest.notifications.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.notifications.domain.Notification;
import com.aulaquest.notifications.domain.rules.NotificationKind;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Los avisos de la organización del hilo. */
public interface Notifications {

	Page<Notification> findByRecipientId(UUID recipientId, Pageable pageable);

	Page<Notification> findByRecipientIdAndReadAtIsNull(UUID recipientId, Pageable pageable);

	long countByRecipientIdAndReadAtIsNull(UUID recipientId);

	/** De esas cuentas, a cuáles ya se les avisó ese hecho: lo lee de la base. */
	@Query("""
			select n.recipientId from Notification n
			where n.kind = :kind and n.referenceId = :referenceId and n.recipientId in :recipientIds
			""")
	Set<UUID> findRecipientsAlreadyNotified(NotificationKind kind, UUID referenceId, Collection<UUID> recipientIds);

	/** Los leídos antes de esa hora, de la organización del hilo; los no leídos no se borran. */
	@Modifying
	@Query("delete from Notification n where n.readAt is not null and n.readAt < :cutoff")
	int deleteReadBefore(Instant cutoff);
}
