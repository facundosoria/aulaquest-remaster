package com.aulaquest.notifications.application;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.notifications.domain.port.Notifications;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La retención de la campana: los avisos leídos hace más de 90 días se borran; los no leídos no, como el sistema
 * viejo ({@code services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/notifications/retention/NotificationRetentionProperties.java:14-18},
 * {@code UserNotificationRetentionJob.java:68-80}). Una organización a la vez, cada una en su transacción: si una
 * falla, las demás siguen.
 *
 * <p>Es un solo {@code DELETE} por la hora de lectura: nadie cambia esa hora en un aviso que ya está leído, así
 * que no hay fila que leer y después escribir ni bloqueo que tomar.
 */
@Service
public class NotificationRetention {

	/** Cuántos días se guarda un aviso leído. */
	public static final Duration KEEP_READ = Duration.ofDays(90);

	private static final Logger log = LoggerFactory.getLogger(NotificationRetention.class);

	private final OrganizationDirectory organizations;
	private final Notifications notifications;
	private final TransactionTemplate transaction;

	public NotificationRetention(OrganizationDirectory organizations, Notifications notifications,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.notifications = notifications;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** @return cuántos avisos borró, en todas las organizaciones activas */
	public int purge(Instant now) {
		int deleted = 0;
		for (UUID organization : organizations.activeIds()) {
			try {
				deleted += purgeOrganization(organization, now);
			} catch (RuntimeException e) {
				log.error("No se pudo purgar los avisos leídos de la organización {}", organization, e);
			}
		}
		return deleted;
	}

	/** @return cuántos avisos borró en esa organización */
	int purgeOrganization(UUID organizationId, Instant now) {
		return TenantScope.call(organizationId,
				() -> transaction.execute(status -> notifications.deleteReadBefore(now.minus(KEEP_READ))));
	}
}
