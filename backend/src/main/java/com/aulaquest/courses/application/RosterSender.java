package com.aulaquest.courses.application;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.InvitationSlot;
import com.aulaquest.courses.domain.NotSentReason;
import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.InvitationSlots;
import com.aulaquest.courses.domain.port.RosterEntries;
import com.aulaquest.courses.domain.rules.EnrollmentRules;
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
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Manda las invitaciones encoladas de todas las organizaciones, las más viejas primero, sin pasar el tope de la
 * instalación ({@link InvitationSlot}). Cada fila va en su transacción: el lugar del tope, la cuenta, el correo y la
 * marca de la fila se confirman juntos o ninguno, así que un corte la deja en cola sin nada a medias.
 *
 * <p>Lo que pidió la propia persona (el registro con código) sale primero y tiene sus lugares
 * ({@link InvitationSlot#FOR_REGISTRATION}). El registro usa los demás solo si no hay envíos del personal en cola, y el
 * personal usa los del registro solo si no queda registro en cola. El reparto es por número de lugar, así que vale
 * bajo el bloqueo de la fila, sin contar y con cualquier cantidad de instancias.
 */
@Service
public class RosterSender {

	/** Cuántas filas de cada origen (registro y personal) se intentan por vuelta, salgan o no. */
	static final int BATCH = 20;
	/** Con esta cantidad de filas que la base no dejó atender, la vuelta se corta. */
	private static final int MAX_DEFERRED = 2;
	private static final Logger log = LoggerFactory.getLogger(RosterSender.class);

	/** {@code FULL}: no queda lugar. {@code DEFERRED}: la base falla y la fila sigue en cola. */
	private enum Outcome {
		SENT, NOT_SENT, FULL, DEFERRED
	}

	private record Waiting(UUID organizationId, UUID entryId, Instant queuedAt, boolean requested) {
	}

	private final InvitationSlots slots;
	private final RosterEntries entries;
	private final Cohorts cohorts;
	private final RosterEnrollments enrollments;
	private final StudentInvitations students;
	private final RosterNotices notices;
	private final OrganizationDirectory organizations;
	private final MailSender mail;
	private final CoursesTime time;
	private final TransactionTemplate transaction;

	public RosterSender(InvitationSlots slots, RosterEntries entries, Cohorts cohorts, RosterEnrollments enrollments,
			StudentInvitations students, RosterNotices notices, OrganizationDirectory organizations, MailSender mail,
			CoursesTime time,
			PlatformTransactionManager transactions) {
		this.slots = slots;
		this.entries = entries;
		this.cohorts = cohorts;
		this.enrollments = enrollments;
		this.students = students;
		this.notices = notices;
		this.organizations = organizations;
		this.mail = mail;
		this.time = time;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** @return cuántos correos salieron en esta vuelta */
	public int sendBatch() {
		transaction.executeWithoutResult(tx -> notices.forgetExpired(time.now()));
		if (transaction.execute(tx -> slots.countFree(freeSince())) == 0) {
			return 0;
		}
		List<Waiting> requested = waiting(true);
		List<Waiting> staff = waiting(false);
		List<Waiting> all = new ArrayList<>(requested);
		all.addAll(staff);
		int sent = 0;
		int deferred = 0;
		// Con la tanda completa puede haber más registro detrás.
		boolean requestedLeft = requested.size() == BATCH;
		boolean requestedFull = false;
		for (Waiting waiting : all) {
			if (waiting.requested() && requestedFull) {
				continue;
			}
			Outcome outcome = send(waiting, waiting.requested() ? !staff.isEmpty() : requestedLeft);
			if (outcome == Outcome.FULL) {
				if (!waiting.requested()) {
					break;
				}
				// Sin lugar para el registro: el personal sigue con los suyos.
				requestedFull = true;
				requestedLeft = true;
			}
			if (outcome == Outcome.DEFERRED) {
				requestedLeft |= waiting.requested();
				if (++deferred == MAX_DEFERRED) {
					break;
				}
			}
			sent += outcome == Outcome.SENT ? 1 : 0;
		}
		return sent;
	}

	/** Las más viejas de ese origen, de todas las organizaciones. */
	private List<Waiting> waiting(boolean requested) {
		List<Waiting> all = new ArrayList<>();
		for (UUID organizationId : organizations.activeIds()) {
			TenantScope.run(organizationId, () -> entries.findQueued(requested, Limit.of(BATCH)).forEach(
					entry -> all.add(new Waiting(organizationId, entry.id(), entry.queuedAt(), requested))));
		}
		all.sort(Comparator.comparing(Waiting::queuedAt).thenComparing(Waiting::entryId));
		return all.subList(0, Math.min(BATCH, all.size()));
	}

	/**
	 * Ante el 409, el choque de datos o una falla pasajera (interbloqueo, espera vencida, serialización) se reintenta
	 * una vez en otra transacción. Si la base sigue sin poder, la fila pasa al final de la cola; cualquier otro error la
	 * deja en "no se puede invitar": no vuelve sola a la cola ni frena a las de atrás.
	 */
	private Outcome send(Waiting waiting, boolean otherWaits) {
		return TenantScope.call(waiting.organizationId(), () -> {
			RuntimeException failure = null;
			for (int attempt = 0; attempt < 2; attempt++) {
				try {
					return transaction.execute(tx -> sendOne(waiting, otherWaits));
				} catch (RuntimeException e) {
					failure = e;
					if (!isWorthRetrying(e)) {
						break;
					}
				}
			}
			if (failure instanceof ConcurrencyFailureException || DatabaseOutage.causedBy(failure)) {
				defer(waiting.entryId());
				return Outcome.DEFERRED;
			}
			// Sin el mensaje del error: puede traer el correo.
			log.warn("No se pudo invitar la fila {} de la lista ({}).", waiting.entryId(),
					failure.getClass().getSimpleName());
			transaction.executeWithoutResult(
					tx -> entries.lockQueued(waiting.entryId()).ifPresent(RosterEntry::cannotInvite));
			return Outcome.NOT_SENT;
		});
	}

	private void defer(UUID entryId) {
		try {
			transaction.executeWithoutResult(
					tx -> entries.lockQueued(entryId).ifPresent(entry -> entry.defer(time.now())));
		} catch (RuntimeException e) {
			// Con la base caída tampoco se puede mover: sigue donde estaba.
			log.warn("No se pudo mover la fila {} al final de la cola ({}).", entryId, e.getClass().getSimpleName());
		}
	}

	private static boolean isWorthRetrying(RuntimeException failure) {
		return failure instanceof DataIntegrityViolationException || failure instanceof ConcurrencyFailureException
				|| failure instanceof ProblemException problem && problem.type() == ProblemType.CONFLICT;
	}

	/** El lugar primero, después la fila; la organización y la cuenta las toma {@code identity}. */
	private Outcome sendOne(Waiting waiting, boolean otherWaits) {
		UUID entryId = waiting.entryId();
		List<InvitationSlot> slot = lockSlot(waiting.requested(), otherWaits);
		if (slot.isEmpty()) {
			return Outcome.FULL;
		}
		RosterEntry entry = entries.lockQueued(entryId).orElse(null);
		if (entry == null) {
			return Outcome.NOT_SENT;
		}
		Cohort cohort = cohorts.findByIdAndActiveTrue(entry.cohortId()).orElse(null);
		if (cohort == null || enrollments.emails(entry.cohortId()).contains(entry.email())) {
			entry.unqueue();
			return Outcome.NOT_SENT;
		}
		Optional<EnrollmentRules.Closed> closed = cohort.enrollmentRules()
				.check(cohort.status() == CohortStatus.ACTIVE, time.today(), enrollments.occupied(entry.cohortId()));
		if (closed.isPresent()) {
			entry.holdBack(NotSentReason.of(closed.get()));
			return Outcome.NOT_SENT;
		}
		Instant now = time.now();
		StudentInvitations.Delivery delivery = students.deliver(entry.email(), entry.firstNames(), entry.lastNames(),
				entry.selfRequested());
		switch (delivery.result()) {
			case INVITED -> {
				// Con el tope de enlaces agotado no salió nada: ni figura como enviada ni gasta lugar.
				if (!delivery.mailed()) {
					entry.holdBack(NotSentReason.RECENTLY_SENT);
					return Outcome.NOT_SENT;
				}
				entry.invited(now);
			}
			case ALREADY_ACTIVE -> {
				UUID organizationId = TenantScope.current().orElseThrow();
				// El mismo motivo que sin enlace: no dice si la cuenta está activada.
				if (!notices.allow(organizationId, entry.email(), now)) {
					entry.holdBack(NotSentReason.RECENTLY_SENT);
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

	private List<InvitationSlot> lockSlot(boolean requested, boolean otherWaits) {
		int reserved = InvitationSlot.FOR_REGISTRATION;
		return requested ? slots.lockFreeUpTo(freeSince(), otherWaits ? reserved : Integer.MAX_VALUE, Limit.of(1))
				: slots.lockFreeFrom(freeSince(), otherWaits ? reserved + 1 : 1, Limit.of(1));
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
