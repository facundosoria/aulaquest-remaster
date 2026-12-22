package com.aulaquest.notifications.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.aulaquest.notifications.domain.Notification;
import com.aulaquest.notifications.domain.port.Notifications;
import com.aulaquest.notifications.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La campana de una cuenta: lo único que hace es sobre sus propios avisos. Un aviso de otra cuenta, o de otra
 * organización, no existe: 404 al marcarlo, ausente al listar. No hay un contador guardado (se cuenta con un
 * índice sobre los no leídos), así que no hay nada que bloquear para mantenerlo.
 *
 * <p>Marcar leído toma la fila para actualizar, la relee y recién ahí toma la hora: dos marcas a la vez dejan la
 * hora de la primera, y una fila que ya estaba leída no cambia (criterio 3). Marcar todos hace lo mismo en tandas
 * de 500, en orden de id, dentro de una transacción.
 */
@Service
public class NotificationService {

	/** Cuántos avisos sin leer se bloquean y se marcan por vuelta de "marcar todos". */
	static final int READ_ALL_BATCH = 500;

	private final Notifications notifications;
	private final RowLocks locks;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	public NotificationService(Notifications notifications, RowLocks locks, PlatformTransactionManager transactions,
			Clock clock) {
		this.notifications = notifications;
		this.locks = locks;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** Los avisos de quien pide, del más nuevo al más viejo; con {@code unreadOnly}, solo los que le faltan leer. */
	public Page<NotificationView> list(AuthenticatedUser user, boolean unreadOnly, int page, int size) {
		Pageable pageable = Pages.request(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		return readOnly.execute(status -> (unreadOnly
				? notifications.findByRecipientIdAndReadAtIsNull(user.accountId(), pageable)
				: notifications.findByRecipientId(user.accountId(), pageable)).map(NotificationView::of));
	}

	public long unreadCount(AuthenticatedUser user) {
		return readOnly.execute(status -> notifications.countByRecipientIdAndReadAtIsNull(user.accountId()));
	}

	/** Marca uno como leído; si ya lo estaba no cambia su hora de lectura. 404 si no es de quien pide. */
	public NotificationView markRead(AuthenticatedUser user, UUID notificationId) {
		return transaction.execute(status -> {
			Notification notification = locks.lockOwn(notificationId, user.accountId())
					.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese aviso."));
			notification.markRead(now());
			return NotificationView.of(notification);
		});
	}

	/** Marca todos los de quien pide; los que ya estaban leídos conservan su hora. @return cuántos cambió */
	public int markAllRead(AuthenticatedUser user) {
		return transaction.execute(status -> {
			int updated = 0;
			while (true) {
				List<Notification> batch = locks.lockUnreadOf(user.accountId(), READ_ALL_BATCH);
				if (batch.isEmpty()) {
					return updated;
				}
				Instant now = now();
				int changed = 0;
				for (Notification notification : batch) {
					if (notification.markRead(now)) {
						changed++;
					}
				}
				if (changed == 0) {
					return updated;
				}
				updated += changed;
			}
		});
	}

	/** La hora se toma después de tener el bloqueo, en microsegundos como la guarda PostgreSQL. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
