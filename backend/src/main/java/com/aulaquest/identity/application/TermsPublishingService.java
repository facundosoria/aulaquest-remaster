package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.aulaquest.identity.domain.TermsAcceptance;
import com.aulaquest.identity.domain.TermsDraft;
import com.aulaquest.identity.domain.TermsText;
import com.aulaquest.identity.domain.TermsVersion;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.domain.port.TermsAcceptances;
import com.aulaquest.identity.domain.port.TermsDrafts;
import com.aulaquest.identity.domain.port.TermsVersions;
import com.aulaquest.identity.spi.event.TermsPublished;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El borrador de los términos y su publicación. Todo lo que escribe toma antes la organización: dos administradores a
 * la vez van de a uno.
 */
@Service
public class TermsPublishingService {

	private final TermsDrafts drafts;
	private final TermsVersions versions;
	private final TermsAcceptances acceptances;
	private final RowLocks locks;
	private final Clock clock;
	private final ApplicationEventPublisher events;

	public TermsPublishingService(TermsDrafts drafts, TermsVersions versions, TermsAcceptances acceptances,
			RowLocks locks, Clock clock, ApplicationEventPublisher events) {
		this.events = events;
		this.drafts = drafts;
		this.versions = versions;
		this.acceptances = acceptances;
		this.locks = locks;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public TermsDraftView draft() {
		return drafts.findFirstBy().map(TermsDraftView::of)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No hay ningún borrador."));
	}

	/**
	 * Sin {@code readId} ni {@code readRevision} crea el borrador; con los dos cambia el que se leyó.
	 */
	@Transactional
	public TermsDraftView save(AuthenticatedUser user, UUID readId, Integer readRevision, String content,
			String summary) {
		if ((readId == null) != (readRevision == null)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El id y la revisión van juntos.");
		}
		locks.lockOrganization(user.organizationId()).orElseThrow();
		Instant now = clock.instant();
		if (readId == null) {
			if (drafts.findFirstBy().isPresent()) {
				throw stale("Ya hay un borrador: cargalo antes de cambiarlo.");
			}
			return TermsDraftView.of(drafts.saveAndFlush(new TermsDraft(content, summary, user.accountId(), now)));
		}
		TermsDraft draft = theOneRead(readId, readRevision);
		draft.write(content, summary, user.accountId(), now);
		return TermsDraftView.of(drafts.saveAndFlush(draft));
	}

	@Transactional
	public void discard(AuthenticatedUser user, UUID readId, int readRevision) {
		locks.lockOrganization(user.organizationId()).orElseThrow();
		drafts.delete(theOneRead(readId, readRevision));
	}

	/**
	 * Publica el borrador que se leyó, con la aceptación de quien publica: las dos cosas o ninguna.
	 *
	 * @param accept sin aceptar no se publica
	 */
	@Transactional
	public TermsVersionView publish(AuthenticatedUser user, UUID readId, int readRevision, Integer graceDays,
			boolean accept) {
		int days = TermsText.graceDays(graceDays);
		if (!accept) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Para publicar hay que aceptar el texto.");
		}
		locks.lockOrganization(user.organizationId()).orElseThrow();
		TermsDraft draft = theOneRead(readId, readRevision);
		// El número y la hora, con la organización tomada. En microsegundos, como la guarda la base.
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		TermsVersion version = versions.save(TermsVersion.publish(draft,
				versions.findFirstByOrderByNumberDesc().orElse(null), days, user.accountId(), now));
		acceptances.save(new TermsAcceptance(user.accountId(), version, TermsAcceptance.Step.PUBLICATION, now));
		drafts.delete(draft);
		events.publishEvent(new TermsPublished(user.organizationId(), version.number(), version.requiredFrom(),
				user.accountId(), now));
		return TermsVersionView.of(version);
	}

	private TermsDraft theOneRead(UUID readId, int readRevision) {
		return drafts.findFirstBy().filter(draft -> draft.isThe(readId, readRevision))
				.orElseThrow(() -> stale("El borrador cambió desde que lo leíste, o ya no está."));
	}

	private static ProblemException stale(String detail) {
		return new ProblemException(ProblemType.CONFLICT, detail);
	}
}
