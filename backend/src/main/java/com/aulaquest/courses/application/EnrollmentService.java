package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.Enrollment;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.EnrollmentWithdrawal;
import com.aulaquest.courses.domain.FinalStatus;
import com.aulaquest.courses.domain.FinalStatusBatch;
import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.EnrollmentWithdrawals;
import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.courses.domain.port.RosterEntries;
import com.aulaquest.courses.domain.rules.EnrollmentRules;
import com.aulaquest.courses.domain.rules.InvitationCodes;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.courses.spi.event.StudentUnenrolled;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountLocks;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.identity.spi.CourseValidations;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las inscripciones: el alumno se inscribe con el código y su legajo; un docente de la cohorte la
 * aprueba, la rechaza, la retira o deshace el retiro. Nace pendiente ({@code PLAN.md} §11 n.º 39),
 * salvo que el alumno esté en la lista de la cohorte: entonces nace validada.
 */
@Service
public class EnrollmentService {

	/** Las que ocupan lugar, y las que el alumno ve como suyas. */
	static final Set<EnrollmentStatus> PLACE_HOLDING = Set.of(EnrollmentStatus.PENDING, EnrollmentStatus.VALIDATED);
	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("enrolledAt"), Sort.Order.asc("id"));
	private static final Sort OLDEST_FIRST = Sort.by("enrolledAt", "id");

	private final Enrollments enrollments;
	private final EnrollmentWithdrawals withdrawals;
	private final Cohorts cohorts;
	private final CohortGuard guard;
	private final CoursesTime time;
	private final ApplicationEventPublisher events;
	private final CourseValidations courseValidations;
	private final AccountLocks accountLocks;
	private final AccountDirectory accountDirectory;
	private final RosterEntries roster;

	public EnrollmentService(Enrollments enrollments, EnrollmentWithdrawals withdrawals, Cohorts cohorts,
			CohortGuard guard, CoursesTime time, ApplicationEventPublisher events, CourseValidations courseValidations,
			AccountLocks accountLocks, AccountDirectory accountDirectory, RosterEntries roster) {
		this.accountDirectory = accountDirectory;
		this.roster = roster;
		this.accountLocks = accountLocks;
		this.enrollments = enrollments;
		this.withdrawals = withdrawals;
		this.cohorts = cohorts;
		this.guard = guard;
		this.time = time;
		this.events = events;
		this.courseValidations = courseValidations;
	}

	/**
	 * El alumno se inscribe a la cohorte de ese código. La cohorte queda bloqueada hasta el final: dos
	 * alumnos que se inscriben a la vez al último lugar no entran los dos.
	 *
	 * <p>Si la lista de la cohorte tiene una fila sin usar con el correo de su cuenta, queda validada, con lo mismo que
	 * pasa al aprobarla. Manda el legajo de la lista; el que escriba vale solo si la lista no lo trae.
	 */
	@Transactional
	public EnrollmentView enroll(AuthenticatedUser user, String invitationCode, String studentNumber) {
		Cohort cohort = cohortWithCode(invitationCode);
		long occupied = enrollments.countByCohortIdAndActiveTrueAndStatusIn(cohort.id(), PLACE_HOLDING);
		cohort.enrollmentRules().check(cohort.status() == CohortStatus.ACTIVE, time.today(), occupied)
				.ifPresent(EnrollmentService::notOpen);
		if (enrollments.existsByCohortIdAndAccountIdAndActiveTrue(cohort.id(), user.accountId())) {
			throw new ProblemException(ProblemType.CONFLICT, "Ya tiene una inscripción en esta cohorte.");
		}
		Optional<RosterEntry> listed = waitingEntry(cohort.id(), user.accountId());
		String number = listed.map(RosterEntry::studentNumber)
				.orElseGet(() -> Enrollment.studentNumber(studentNumber));
		if (enrollments.existsByCohortIdAndStudentNumberAndActiveTrueAndStatusIn(cohort.id(), number, PLACE_HOLDING)) {
			throw new ProblemException(ProblemType.CONFLICT, "Ese legajo ya lo usa otro alumno de esta cohorte.");
		}
		Instant now = time.now();
		try {
			Enrollment saved = enrollments.saveAndFlush(listed.isPresent()
					? Enrollment.fromRoster(cohort.id(), user.accountId(), number, now)
					: Enrollment.pending(cohort.id(), user.accountId(), number, now));
			requireStillStudent(user.accountId());
			listed.ifPresent(entry -> {
				entry.use(user.accountId());
				validated(saved, now);
			});
			return EnrollmentView.of(saved);
		} catch (DataIntegrityViolationException e) {
			if (!UniqueKeys.violated(e, "courses_enrollment_account_key")
					&& !UniqueKeys.violated(e, "courses_enrollment_student_number_key")) {
				throw e;
			}
			throw new ProblemException(ProblemType.CONFLICT, "Ya tiene una inscripción en esta cohorte, o el legajo lo usa otro.");
		}
	}

	/** Las cohortes que esperan al alumno: las que, si confirma ahora, lo dejan validado. */
	@Transactional(readOnly = true)
	public List<AvailableCohort> available(AuthenticatedUser user) {
		Optional<AccountSummary> account = accountDirectory.find(user.accountId()).filter(AccountSummary::isStudent);
		if (account.isEmpty()) {
			return List.of();
		}
		Map<UUID, RosterEntry> entries = roster.findByEmailAndAccountIdIsNull(account.get().email()).stream()
				.filter(entry -> !entry.isUsed())
				.collect(Collectors.toMap(RosterEntry::cohortId, Function.identity()));
		return cohorts.findByIdInAndActiveTrue(entries.keySet()).stream()
				.filter(cohort -> confirmable(cohort, user.accountId(), entries.get(cohort.id()).studentNumber()))
				.sorted(Comparator.comparing(Cohort::startDate).thenComparing(Cohort::name))
				.map(cohort -> new AvailableCohort(cohort.id(), cohort.name(), cohort.startDate(), cohort.endDate(),
						cohort.invitationCode(), entries.get(cohort.id()).studentNumber()))
				.toList();
	}

	/** Si confirmar ahora valida. El que no, no aparece, sin decir por qué: tampoco quién tiene su legajo. */
	private boolean confirmable(Cohort cohort, UUID accountId, String listedNumber) {
		return cohort.holdsInvitationCode()
				&& cohort.enrollmentRules()
						.check(cohort.status() == CohortStatus.ACTIVE, time.today(),
								enrollments.countByCohortIdAndActiveTrueAndStatusIn(cohort.id(), PLACE_HOLDING))
						.isEmpty()
				&& !enrollments.existsByCohortIdAndAccountIdAndActiveTrue(cohort.id(), accountId)
				&& !enrollments.existsByCohortIdAndAccountIdAndActiveFalse(cohort.id(), accountId)
				&& (listedNumber == null || !enrollments.existsByCohortIdAndStudentNumberAndActiveTrueAndStatusIn(
						cohort.id(), listedNumber, PLACE_HOLDING));
	}

	/**
	 * La fila de la lista que valida a la cuenta, bloqueada: sin usar y con su correo. A quien retiraron de la cohorte
	 * no lo devuelve la lista: decide el docente. Con la cohorte tomada.
	 */
	private Optional<RosterEntry> waitingEntry(UUID cohortId, UUID accountId) {
		if (enrollments.existsByCohortIdAndAccountIdAndActiveFalse(cohortId, accountId)) {
			return Optional.empty();
		}
		return accountDirectory.find(accountId)
				.flatMap(account -> roster.findForUpdateByCohortIdAndEmail(cohortId, account.email()))
				.filter(entry -> !entry.isUsed());
	}

	/** Las suyas que ocupan lugar (pendientes y validadas), la más nueva primero. */
	@Transactional(readOnly = true)
	public List<EnrollmentView> mine(AuthenticatedUser user) {
		return enrollments.findMine(user.accountId(), PLACE_HOLDING, NEWEST_FIRST).stream().map(EnrollmentView::of)
				.toList();
	}

	/** Las de la cohorte, sin retirar o (con {@code withdrawn}) las retiradas, en el orden en que llegaron. */
	@Transactional(readOnly = true)
	public Page<ListedEnrollment> list(AuthenticatedUser user, UUID cohortId, EnrollmentStatus status, boolean withdrawn,
			int page, int size) {
		guard.require(cohortId, user, CohortAccess::canReadEnrollments);
		Pageable pageable = Pages.request(page, size, OLDEST_FIRST);
		Page<Enrollment> found = status == null ? enrollments.findByCohortIdAndActive(cohortId, !withdrawn, pageable)
				: enrollments.findByCohortIdAndActiveAndStatus(cohortId, !withdrawn, status, pageable);
		Map<UUID, AccountSummary> accounts = accountDirectory
				.findAll(found.stream().map(Enrollment::accountId).toList()).stream()
				.collect(Collectors.toMap(AccountSummary::id, Function.identity()));
		return found.map(enrollment -> listed(enrollment, accounts.get(enrollment.accountId())));
	}

	private static ListedEnrollment listed(Enrollment enrollment, AccountSummary account) {
		return account == null ? new ListedEnrollment(EnrollmentView.of(enrollment), null, null, null)
				: new ListedEnrollment(EnrollmentView.of(enrollment), account.firstNames(), account.lastNames(),
						account.email());
	}

	/**
	 * Aprobar valida una pendiente. En la misma transacción la cuenta del alumno
	 * deja de estar pendiente de curso; se bloquea al final, después de escribir la inscripción. Retirarlo no la
	 * vuelve atrás.
	 */
	@Transactional
	public EnrollmentView approve(AuthenticatedUser user, UUID enrollmentId, String reason) {
		Enrollment enrollment = resolvable(user, enrollmentId);
		Instant now = time.now();
		enrollment.approve(reason, user.accountId(), now);
		Enrollment saved = enrollments.saveAndFlush(enrollment);
		validated(saved, now);
		return EnrollmentView.of(saved);
	}

	/** Lo que pasa cuando una inscripción queda validada, por aprobación o por la lista. */
	private void validated(Enrollment saved, Instant now) {
		courseValidations.studentValidated(saved.accountId());
		events.publishEvent(new StudentEnrolled(organization(), saved.cohortId(), saved.accountId(), saved.id(), now));
	}

	/** Un rechazo no se anuncia: el alumno nunca cursó. */
	@Transactional
	public EnrollmentView reject(AuthenticatedUser user, UUID enrollmentId, String reason) {
		Enrollment enrollment = resolvable(user, enrollmentId);
		enrollment.reject(reason, user.accountId(), time.now());
		return EnrollmentView.of(enrollments.saveAndFlush(enrollment));
	}

	/**
	 * Retira una pendiente o una validada. Solo la validada se anuncia: la pendiente nunca cursó.
	 * Bloquea la cohorte, como archivar: si el archivo entra a la vez, uno espera al otro y no queda
	 * una cohorte archivada con un alumno retirado después ({@code StudentUnenrolled} tras
	 * {@code CohortArchived}).
	 */
	@Transactional
	public EnrollmentView withdraw(AuthenticatedUser user, UUID enrollmentId, String reason) {
		Cohort cohort = lockedCohortOf(user, enrollmentId);
		Enrollment enrollment = find(enrollmentId);
		boolean wasStudying = enrollment.isValidatedAndActive();
		Instant now = time.now();
		EnrollmentWithdrawal withdrawal = enrollment.withdraw(reason, user.accountId(), now);
		Enrollment saved = enrollments.saveAndFlush(enrollment);
		withdrawals.save(withdrawal);
		if (wasStudying) {
			events.publishEvent(new StudentUnenrolled(organization(), saved.cohortId(), saved.accountId(), saved.id(), now));
		}
		return EnrollmentView.of(saved);
	}

	/**
	 * Deshace un retiro: la inscripción vuelve con el estado, el legajo y la condición final que tenía. Ocupa
	 * lugar otra vez, así que una cohorte llena no la recibe; el período de inscripción no se mira (como el
	 * sistema viejo). Si mientras tanto la cuenta se inscribió de nuevo, o el legajo lo tomó otro, 409. Solo la
	 * validada se anuncia. Bloquea la cohorte, como inscribirse, retirar y archivar.
	 */
	@Transactional
	public EnrollmentView reactivate(AuthenticatedUser user, UUID enrollmentId) {
		Cohort cohort = lockedCohortOf(user, enrollmentId);
		Enrollment enrollment = find(enrollmentId);
		// Antes de cambiarla: las consultas de abajo no la tienen que contar.
		if (enrollment.isActive()) {
			throw new ProblemException(ProblemType.CONFLICT, "La inscripción ya está activa.");
		}
		if (enrollments.existsByCohortIdAndAccountIdAndActiveTrue(cohort.id(), enrollment.accountId())) {
			throw new ProblemException(ProblemType.CONFLICT, "El alumno ya tiene otra inscripción en esta cohorte.");
		}
		if (enrollments.existsByCohortIdAndStudentNumberAndActiveTrueAndStatusIn(cohort.id(),
				enrollment.studentNumber(), PLACE_HOLDING)) {
			throw new ProblemException(ProblemType.CONFLICT, "Ese legajo ya lo usa otro alumno de esta cohorte.");
		}
		if (cohort.enrollmentRules().isFull(
				enrollments.countByCohortIdAndActiveTrueAndStatusIn(cohort.id(), PLACE_HOLDING))) {
			notOpen(EnrollmentRules.Closed.FULL);
		}
		Instant now = time.now();
		enrollment.reactivate(user.accountId(), now);
		Enrollment saved = enrollments.saveAndFlush(enrollment);
		// Retirada no ataba el rol: pudo dejar de ser alumno mientras tanto.
		requireStillStudent(saved.accountId());
		if (saved.isValidatedAndActive()) {
			events.publishEvent(new StudentEnrolled(organization(), saved.cohortId(), saved.accountId(), saved.id(), now));
		}
		return EnrollmentView.of(saved);
	}

	/**
	 * Al final, con la inscripción ya escrita: toma la cuenta, así un cambio de rol a la vez la ve, o se lo ve acá y no
	 * queda nada.
	 */
	private void requireStillStudent(UUID accountId) {
		if (accountLocks.lockAll(List.of(accountId)).stream().noneMatch(AccountSummary::isStudent)) {
			throw new ProblemException(ProblemType.CONFLICT, "La cuenta ya no es de un alumno: no puede quedar inscripta.");
		}
	}

	/**
	 * La cohorte de la inscripción, bloqueada, para quien puede resolverla y si no está archivada. Se pide solo el
	 * id de la cohorte: la inscripción se lee después, con el bloqueo tomado, y así se ve lo que confirmó el que
	 * lo tenía (un retiro o una reinscripción a la vez).
	 */
	private Cohort lockedCohortOf(AuthenticatedUser user, UUID enrollmentId) {
		UUID cohortId = enrollments.findCohortIdOf(enrollmentId).orElseThrow(EnrollmentService::noSuchEnrollment);
		Cohort cohort = guard.requireLocked(cohortId, user, CohortAccess::canWriteEnrollments).cohort();
		if (cohort.status() == CohortStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: sus inscripciones no cambian.");
		}
		return cohort;
	}

	/**
	 * Carga la condición final de un lote de inscripciones de la cohorte. Bloquea la cohorte, como
	 * archivar: el archivo nunca ve un lote a medias. Revisa todo el lote antes de cambiar una sola.
	 */
	@Transactional
	public List<EnrollmentView> recordFinalStatuses(AuthenticatedUser user, UUID cohortId,
			List<FinalStatusBatch.Entry> entries) {
		Cohort cohort = guard.requireLocked(cohortId, user, CohortAccess::canWriteEnrollments).cohort();
		FinalStatusBatch batch = FinalStatusBatch.of(entries);
		if (cohort.status() != CohortStatus.ACTIVE) {
			throw new ProblemException(ProblemType.CONFLICT, "La condición final se carga con la cohorte activa.");
		}
		Map<UUID, Enrollment> found = enrollments.findByIdIn(batch.statuses().keySet()).stream()
				.collect(Collectors.toMap(Enrollment::id, Function.identity()));
		batch.statuses().keySet().forEach(id -> {
			Enrollment enrollment = found.get(id);
			if (enrollment == null || !enrollment.cohortId().equals(cohortId) || !enrollment.isValidatedAndActive()) {
				throw new ProblemException(ProblemType.CONFLICT, "La inscripción " + id
						+ " no es una inscripción validada y sin retirar de esta cohorte.", Map.of("enrollmentId", id));
			}
		});
		Instant now = time.now();
		List<EnrollmentView> saved = new ArrayList<>(batch.statuses().size());
		for (Map.Entry<UUID, FinalStatus> item : batch.statuses().entrySet()) {
			Enrollment enrollment = found.get(item.getKey());
			enrollment.recordFinalStatus(item.getValue(), user.accountId(), now);
			saved.add(EnrollmentView.of(enrollments.save(enrollment)));
		}
		return saved;
	}

	/** Aprobar o rechazar: de un docente de la cohorte, y con la cohorte activa (como el sistema viejo). */
	private Enrollment resolvable(AuthenticatedUser user, UUID enrollmentId) {
		Enrollment enrollment = find(enrollmentId);
		Cohort cohort = guard.require(enrollment.cohortId(), user, CohortAccess::canWriteEnrollments).cohort();
		if (cohort.status() != CohortStatus.ACTIVE) {
			throw new ProblemException(ProblemType.CONFLICT, "Solo se resuelven inscripciones de una cohorte activa.");
		}
		return enrollment;
	}

	private Enrollment find(UUID enrollmentId) {
		return enrollments.findById(enrollmentId).orElseThrow(EnrollmentService::noSuchEnrollment);
	}

	private static ProblemException noSuchEnrollment() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa inscripción.");
	}

	/**
	 * La cohorte viva con ese código, bloqueada. Si el código fue de una que ya se archivó, el alumno
	 * sabe que cerró (409); un código que no existe, o que ni siquiera es un código, es 404.
	 */
	private Cohort cohortWithCode(String rawCode) {
		String code = InvitationCodes.normalize(rawCode).orElseThrow(EnrollmentService::noSuchCode);
		return cohorts.findForUpdateByInvitationCodeAndActiveTrueAndStatusIn(code, CohortService.LIVE)
				.orElseGet(() -> {
					cohorts.findFirstByInvitationCodeAndActiveTrueAndStatusOrderByUpdatedAtDesc(code, CohortStatus.ARCHIVED)
							.ifPresent(archived -> notOpen(EnrollmentRules.Closed.NOT_ACTIVE));
					throw noSuchCode();
				});
	}

	private static void notOpen(EnrollmentRules.Closed reason) {
		String detail = switch (reason) {
			case NOT_ACTIVE -> "La cohorte no está activa: no acepta inscripciones.";
			case CLOSED -> "La inscripción a esta cohorte está cerrada.";
			case FULL -> "La cohorte no tiene más lugares.";
		};
		throw new ProblemException(ProblemType.COHORT_NOT_OPEN, detail, Map.of("reason", reason.name()));
	}

	private static ProblemException noSuchCode() {
		return new ProblemException(ProblemType.NOT_FOUND, "No hay ninguna cohorte con ese código.");
	}

	private static UUID organization() {
		return TenantScope.current().orElseThrow();
	}
}
