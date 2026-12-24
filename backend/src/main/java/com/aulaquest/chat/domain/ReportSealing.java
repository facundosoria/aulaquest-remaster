package com.aulaquest.chat.domain;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableTexts;
import com.aulaquest.platform.spi.tenant.TenantScope;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

/**
 * Cifra el comentario de un {@link Report} al insertarlo y las notas al resolverlo (que es una actualización), y
 * descifra los dos al cargarlo. Lo crea Spring para Hibernate.
 */
public class ReportSealing {

	private final MessageSeal seal;
	private final UnreadableTexts unreadable;

	public ReportSealing(MessageSeal seal, UnreadableTexts unreadable) {
		this.seal = seal;
		this.unreadable = unreadable;
	}

	@PrePersist
	void seal(Report report) {
		report.sealComment(seal, TenantScope.current()
				.orElseThrow(() -> new IllegalStateException("Un reporte se guarda dentro de una organización")));
	}

	@PreUpdate
	void sealNotes(Report report) {
		report.sealNotes(seal);
	}

	@PostLoad
	void open(Report report) {
		report.openWith(seal, unreadable);
	}
}
