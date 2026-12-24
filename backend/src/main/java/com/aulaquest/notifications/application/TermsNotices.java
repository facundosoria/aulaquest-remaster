package com.aulaquest.notifications.application;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.event.TermsPublished;
import com.aulaquest.notifications.domain.rules.NotificationKind;
import com.aulaquest.notifications.domain.rules.NotificationTexts;
import org.springframework.stereotype.Service;

/**
 * El aviso de una versión nueva de los términos: a cada cuenta activada, menos a quien publicó. Va de a tandas, cada
 * una en su transacción: si una falla quedan avisadas las anteriores, y a las demás igual se los piden sus datos
 * propios.
 */
@Service
public class TermsNotices {

	private final AccountDirectory accounts;
	private final FreshReads reads;
	private final Inbox inbox;

	public TermsNotices(AccountDirectory accounts, FreshReads reads, Inbox inbox) {
		this.accounts = accounts;
		this.reads = reads;
		this.inbox = inbox;
	}

	/** @return cuántos avisos creó */
	public int termsPublished(TermsPublished event) {
		UUID reference = referenceOf(event);
		NotificationTexts.Text text = NotificationTexts.termsPublished();
		int created = 0;
		List<UUID> batch = next(null);
		while (!batch.isEmpty()) {
			created += inbox.deliverAll(batch.stream()
					.map(recipient -> new NotificationDraft(NotificationKind.TERMS_PUBLISHED, recipient,
							event.publishedBy(), reference, null, null, text))
					.toList());
			batch = next(batch.getLast());
		}
		return created;
	}

	private List<UUID> next(UUID after) {
		return reads.read(() -> accounts.activatedIds(after, AccountDirectory.MAX_IDS));
	}

	/** El evento no trae el id de la versión: la organización y el número la dicen, y no se repiten. */
	private static UUID referenceOf(TermsPublished event) {
		return UUID.nameUUIDFromBytes(("terms:" + event.organizationId() + ":" + event.version())
				.getBytes(StandardCharsets.UTF_8));
	}
}
