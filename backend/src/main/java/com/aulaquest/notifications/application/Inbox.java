package com.aulaquest.notifications.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.notifications.domain.Notification;
import com.aulaquest.notifications.domain.port.NotificationWrites;
import com.aulaquest.notifications.domain.port.Notifications;
import com.aulaquest.notifications.domain.rules.NotificationKind;
import com.aulaquest.notifications.domain.rules.NotificationLinks;
import com.aulaquest.notifications.domain.rules.NotificationTexts;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El único que escribe avisos (la regla de seguridad en un solo punto, {@code AGENTS.md} "Cómo se trabaja" n.º 7).
 * Por cada pedido ({@link NotificationDraft}):
 *
 * <ul>
 *   <li>el tipo es uno de la lista ({@link NotificationKind}) y el enlace sale de él y de ids
 *       ({@link NotificationLinks}): nada que venga de un evento llega a la columna del enlace;</li>
 *   <li>el título y el cuerpo ya vienen de {@link NotificationTexts}; acá se comprueba que entren en la columna
 *       (un título de más de 120 o un cuerpo de más de 500 es un error de programación);</li>
 *   <li>nadie se avisa a sí mismo: si el destinatario es quien causó el hecho, no se crea;</li>
 *   <li>un mismo hecho no da dos avisos a la misma cuenta: el único {@code (recipient_id, kind, reference_id)} lo
 *       hace cumplir la base y acá se saltea de antemano a quien ya lo tiene. Si dos publicaciones del mismo
 *       evento llegan a la vez y una choca contra el único, esa transacción se deshace entera y se vuelve a
 *       hacer, salteando lo que la otra ya escribió.</li>
 * </ul>
 *
 * <p>Corre en una transacción propia ({@code REQUIRES_NEW}) y en la organización del hilo: sin organización no
 * escribe (el aviso quedaría sin dueño). Todos los avisos de una llamada entran juntos o ninguno.
 */
@Service
public class Inbox {

	/** El único de la tabla, con el nombre que le da la migración. */
	static final String REFERENCE_CONSTRAINT = "notifications_notification_reference_key";
	/** Cada vuelta perdida es porque otra publicación del mismo hecho escribió primero. */
	private static final int MAX_ATTEMPTS = 3;
	/** El tamaño de cada consulta "a quién ya se le avisó". */
	private static final int LOOKUP_CHUNK = 500;

	private final Notifications notifications;
	private final NotificationWrites writes;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public Inbox(Notifications notifications, NotificationWrites writes, PlatformTransactionManager transactions,
			Clock clock) {
		this.notifications = notifications;
		this.writes = writes;
		this.transaction = new TransactionTemplate(transactions);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	/** @return cuántos avisos creó (0 o 1) */
	public int deliver(NotificationDraft draft) {
		return deliverAll(List.of(draft));
	}

	/**
	 * Crea los avisos que faltan, todos en una transacción.
	 *
	 * @return cuántos creó: sin los que se dirigían a quien causó el hecho ni los que ya existían
	 */
	public int deliverAll(List<NotificationDraft> drafts) {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se escriben avisos.");
		}
		if (drafts.isEmpty()) {
			return 0;
		}
		for (int attempt = 1;; attempt++) {
			try {
				return transaction.execute(status -> insertMissing(drafts));
			} catch (DataIntegrityViolationException otherWroteFirst) {
				if (!UniqueKeys.violated(otherWroteFirst, REFERENCE_CONSTRAINT) || attempt >= MAX_ATTEMPTS) {
					throw otherWroteFirst;
				}
			}
		}
	}

	private int insertMissing(List<NotificationDraft> drafts) {
		// Quién causó el hecho no se avisa a sí mismo; y un mismo (cuenta, tipo, hecho) repetido en la lista es uno.
		Map<Key, NotificationDraft> wanted = new LinkedHashMap<>();
		for (NotificationDraft draft : drafts) {
			if (!draft.recipientId().equals(draft.actorId())) {
				wanted.putIfAbsent(new Key(draft.kind(), draft.referenceId(), draft.recipientId()), draft);
			}
		}
		removeAlreadyNotified(wanted);
		if (wanted.isEmpty()) {
			return 0;
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		List<Notification> created = new ArrayList<>(wanted.size());
		for (NotificationDraft draft : wanted.values()) {
			created.add(toNotification(draft, now));
		}
		writes.insertAll(created);
		return created.size();
	}

	/** Lo lee de la base, en la transacción nueva: lo que otro confirmó hace un instante ya está. */
	private void removeAlreadyNotified(Map<Key, NotificationDraft> wanted) {
		Map<Group, List<UUID>> byFact = new LinkedHashMap<>();
		for (Key key : wanted.keySet()) {
			byFact.computeIfAbsent(new Group(key.kind(), key.referenceId()), group -> new ArrayList<>())
					.add(key.recipientId());
		}
		byFact.forEach((group, recipients) -> {
			for (int from = 0; from < recipients.size(); from += LOOKUP_CHUNK) {
				List<UUID> chunk = recipients.subList(from, Math.min(from + LOOKUP_CHUNK, recipients.size()));
				Set<UUID> already = notifications.findRecipientsAlreadyNotified(group.kind(), group.referenceId(), chunk);
				already.forEach(recipient -> wanted.remove(new Key(group.kind(), group.referenceId(), recipient)));
			}
		});
	}

	private static Notification toNotification(NotificationDraft draft, Instant now) {
		String title = draft.text().title();
		String body = draft.text().body();
		requireFits(title, NotificationTexts.MAX_TITLE, "El título");
		requireFits(body, NotificationTexts.MAX_BODY, "El cuerpo");
		String link = NotificationLinks.of(draft.kind().link(), draft.cohortId(), draft.subjectId());
		return new Notification(draft.recipientId(), draft.kind(), draft.referenceId(), draft.cohortId(), title, body,
				link, now);
	}

	/** Un texto que no entra en su columna es un error de quien lo armó, no un dato de un usuario. */
	private static void requireFits(String text, int max, String what) {
		int length = text.codePointCount(0, text.length());
		if (length < 1 || length > max) {
			throw new IllegalArgumentException(what + " del aviso tiene que tener de 1 a " + max + " caracteres.");
		}
	}

	private record Key(NotificationKind kind, UUID referenceId, UUID recipientId) {
	}

	private record Group(NotificationKind kind, UUID referenceId) {
	}
}
