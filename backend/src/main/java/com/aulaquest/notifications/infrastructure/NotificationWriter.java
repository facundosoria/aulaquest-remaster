package com.aulaquest.notifications.infrastructure;

import java.util.List;

import com.aulaquest.notifications.domain.Notification;
import com.aulaquest.notifications.domain.port.NotificationWrites;
import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.springframework.stereotype.Repository;

/**
 * Inserta en tandas de {@link #BATCH}: el tamaño se fija en la sesión de esta transacción y no en la
 * configuración de toda la aplicación, que es de todos los módulos. Es un {@code @Repository} para que un único
 * violado salga como {@code DataIntegrityViolationException} y no como la excepción de Hibernate: {@code Inbox}
 * distingue por ahí que otra publicación del mismo hecho escribió primero.
 */
@Repository
class NotificationWriter implements NotificationWrites {

	static final int BATCH = 500;

	private final EntityManager entityManager;

	NotificationWriter(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	public void insertAll(List<Notification> notifications) {
		entityManager.unwrap(Session.class).setJdbcBatchSize(BATCH);
		notifications.forEach(entityManager::persist);
		entityManager.flush();
	}
}
