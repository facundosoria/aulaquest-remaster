package com.aulaquest.courses.application;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.InvitationSlot;
import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.InvitationSlots;
import com.aulaquest.courses.domain.port.RosterEntries;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.identity.spi.StudentInvitations;
import com.aulaquest.platform.spi.error.DatabaseOutage;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Manda las invitaciones encoladas de todas las organizaciones, las más viejas primero, sin pasar el tope de la
 * instalación ({@link InvitationSlot}). Cada fila va en su transacción: el lugar del tope, la cuenta, el correo y la
 * marca de la fila se confirman juntos o ninguno, así que un corte la deja en cola sin nada a medias.
 */
@Service
public class RosterSender {

	/** Cuántas filas se intentan por vuelta, salgan o no. */
	static final int BATCH = 20;
	/** A quien ya activó no se le repite el aviso antes: como mucho tres en 15 minutos. */
	private static final Duration NOTICE_PAUSE = Duration.ofMinutes(5);
	private static final Logger log = LoggerFactory.getLogger(RosterSender.class);

	/** {@code FULL}: no queda lugar. {@code DOWN}: la base falla y la fila sigue en cola. */
	private enum Outcome {
		SENT, NOT_SENT, FULL, DOWN
	}

	private record Waiting(UUID organizationId, UUID entryId, Instant queuedAt) {
	}

	private final InvitationSlots slots;
	private final RosterEntries entries;
	private final Cohorts cohorts;
	private final RosterEnrollments enrollments;
	private final StudentInvitations students;
	private final OrganizationDirectory organizations;
	private final MailSender mail;
	private final CoursesTime time;
	private final TransactionTemplate transaction;

	public RosterSender(InvitationSlots slots, RosterEntries entries, Cohorts cohorts, RosterEnrollments enrollments,
			StudentInvitations students, OrganizationDirectory organizations, MailSender mail, CoursesTime time,
			PlatformTransactionManager transactions) {
		this.slots = slots;
		this.entries = entries;
		this.cohorts = cohorts;
		this.enrollments = enrollments;
		this.students = students;
		this.organizations = organizations;
		this.mail = mail;
		this.time = time;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** @return cuántos correos salieron en esta vuelta */
	public int sendBatch() {
		if (transaction.execute(tx -> slots.countFree(freeSince())) == 0) {
			return 0;
		}
		int sent = 0;
		for (Waiting waiting : waiting()) {
			Outcome outcome = send(waiting);
			if (outcome == Outcome.FULL || outcome == Outcome.DOWN) {
				break;
			}
			sent += outcome == Outcome.SENT ? 1 : 0;
		}
		return sent;
	}

	private List<Waiting> waiting() {
		List<Waiting> all = new ArrayList<>();
		for (UUID organizationId : organizations.activeIds()) {
			TenantScope.run(organizationId, () -> entries.findQueued(Limit.of(BATCH)).forEach(
					entry -> all.add(new Waiting(organizationId, entry.id(), entry.queuedAt()))));
		}
		all.sort(Comparator.comparing(Waiting::queuedAt).thenComparing(Waiting::entryId));
		return all.subList(0, Math.min(BATCH, all.size()));
	}

	/**
	 * Ante el 409 o el choque de {@link StudentInvitations#invite} se reintenta una vez en otra transacción. Lo que
	 * siga fallando deja la fila en "no se puede invitar": no vuelve sola a la cola ni frena a las de atrás.
	 */
	private Outcome send(Waiting waiting) {
		return TenantScope.call(waiting.organizationId(), () -> {
			RuntimeException failure = null;
			for (int attempt = 0; attempt < 2; attempt++) {
				try {
					return transaction.execute(tx -> sendOne(waiting.entryId()));
				} catch (RuntimeException e) {
					failure = e;
					if (!isRace(e)) {
						break;
					}
				}
			}
			if (DatabaseOutage.causedBy(failure)) {
				return Outcome.DOWN;
			}
			// Sin el mensaje del error: puede traer el correo.
			log.warn("No se pudo invitar la fila {} de la lista ({}).", waiting.entryId(),
					failure.getClass().getSimpleName());
			transaction.executeWithoutResult(
					tx -> entries.lockQueued(waiting.entryId()).ifPresent(RosterEntry::cannotInvite));
			return Outcome.NOT_SENT;
		});
	}

	private static boolean isRace(RuntimeException failure) {
		return failure instanceof DataIntegrityViolationException
				|| failure instanceof ProblemException problem && problem.type() == ProblemType.CONFLICT;
	}

	/** El lugar primero, después la fila; la organización y la cuenta las toma {@code identity}. */
	private Outcome sendOne(UUID entryId) {
		List<InvitationSlot> slot = slots.lockFree(freeSince(), Limit.of(1));
		if (slot.isEmpty()) {
			return Outcome.FULL;
		}
		RosterEntry entry = entries.lockQueued(entryId).orElse(null);
		if (entry == null) {
			return Outcome.NOT_SENT;
		}
		Cohort cohort = cohorts.findByIdAndActiveTrue(entry.cohortId())
				.filter(found -> found.status() == CohortStatus.ACTIVE).orElse(null);
		if (cohort == null || enrollments.emails(entry.cohortId()).contains(entry.email())) {
			entry.unqueue();
			return Outcome.NOT_SENT;
		}
		Instant now = time.now();
		switch (students.invite(entry.email(), entry.firstNames(), entry.lastNames())) {
			case INVITED -> {
				entry.invited(now);
			}
			case ALREADY_ACTIVE -> {
				if (entry.invitedAt() != null && entry.invitedAt().isAfter(now.minus(NOTICE_PAUSE))) {
					entry.invited(entry.invitedAt());
					return Outcome.NOT_SENT;
				}
				mail.send(notice(entry.email(), cohort));
				entry.invited(now);
			}
			case NOT_A_STUDENT, INVALID, BLOCKED -> {
				entry.cannotInvite();
				return Outcome.NOT_SENT;
			}
		}
		slot.getFirst().use(time.now());
		return Outcome.SENT;
	}

	private static Mail notice(String email, Cohort cohort) {
		String name = cohort.courseBase().name()
				+ (cohort.displayName() == null ? "" : " (" + cohort.displayName() + ")");
		return new Mail(email, "Te esperan en un curso de AulaQuest",
				"Figurás en la lista de " + name + ".\n\nEntrá a AulaQuest con tu cuenta y confirmá tu inscripción.");
	}

	private Instant freeSince() {
		return time.now().minus(InvitationSlot.WINDOW);
	}
}
