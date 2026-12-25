package com.aulaquest.courses.application;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

import com.aulaquest.courses.application.CohortGuard.Guarded;
import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.CohortProfessor;
import com.aulaquest.courses.domain.ContentKind;
import com.aulaquest.courses.domain.CourseBase;
import com.aulaquest.courses.domain.CourseContent;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.courses.domain.DeletedFile;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.ProfessorAssignment;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.Contents;
import com.aulaquest.courses.domain.port.CourseBases;
import com.aulaquest.courses.domain.port.DeletedFiles;
import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.courses.domain.rules.EnrollmentRules;
import com.aulaquest.courses.domain.rules.InvitationCodes;
import com.aulaquest.courses.domain.rules.NameKeys;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.courses.spi.event.CohortActivated;
import com.aulaquest.courses.spi.event.ProfessorAssigned;
import com.aulaquest.courses.spi.event.ProfessorUnassigned;
import com.aulaquest.identity.spi.AccountSummary;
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
 * Las cohortes de la organización del hilo: crearlas, verlas, editarlas, activarlas, darlas de baja,
 * su código y sus docentes. Quién puede qué en cada una lo decide {@link CohortAccess}.
 *
 * <p>Los eventos se publican dentro de la transacción; los oyentes los reciben después del commit.
 */
@Service
public class CohortService {

	/** Los estados en que una cohorte tiene su código: en archivada queda libre. */
	static final Set<CohortStatus> LIVE = Set.of(CohortStatus.DRAFT, CohortStatus.ACTIVE);
	private static final UUID NO_ID = new UUID(0L, 0L);
	private static final int CODE_ATTEMPTS = 10;
	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("startDate"), Sort.Order.asc("id"));
	/** Los índices únicos de la migración {@code courses_nucleo}. */
	private static final String DISPLAY_NAME_KEY_INDEX = "courses_cohort_display_name_key";
	private static final String INVITATION_CODE_KEY_INDEX = "courses_cohort_invitation_code_key";

	private final Cohorts cohorts;
	private final CourseBases courseBases;
	private final Enrollments enrollments;
	private final CohortGuard guard;
	private final ProfessorAccounts professorAccounts;
	private final Contents contents;
	private final DeletedFiles deletedFiles;
	private final CoursesTime time;
	private final ApplicationEventPublisher events;
	private final RandomGenerator random = new SecureRandom();

	public CohortService(Cohorts cohorts, CourseBases courseBases, Enrollments enrollments, CohortGuard guard,
			ProfessorAccounts professorAccounts, Contents contents, DeletedFiles deletedFiles, CoursesTime time,
			ApplicationEventPublisher events) {
		this.contents = contents;
		this.deletedFiles = deletedFiles;
		this.cohorts = cohorts;
		this.courseBases = courseBases;
		this.enrollments = enrollments;
		this.guard = guard;
		this.professorAccounts = professorAccounts;
		this.time = time;
		this.events = events;
	}

	/** Las que puede ver: todas si ve todas; si no, las que da y las que cursa. Las más nuevas primero. */
	@Transactional(readOnly = true)
	public Page<CohortView> list(AuthenticatedUser user, CohortStatus status, UUID courseBaseId, int page, int size) {
		Pageable pageable = Pages.request(page, size, NEWEST_FIRST);
		boolean teaching = professorAccounts.teachesToday(user.accountId());
		Page<Cohort> found = user.has(CoursesPermissions.COHORTS_READ_ALL)
				? cohorts.findAllFiltered(status, courseBaseId, pageable)
				: cohorts.findVisibleTo(user.accountId(), teaching, EnrollmentStatus.VALIDATED, status, courseBaseId,
						pageable);
		List<UUID> ids = found.getContent().stream().map(Cohort::id).toList();
		if (ids.isEmpty()) {
			return found.map(cohort -> CohortView.of(cohort, guard.accessTo(cohort, user)));
		}
		// Papeles y cursadas de toda la página en dos consultas, no dos por cohorte.
		Map<UUID, StaffRole> roles = teaching ? cohorts.findProfessorships(user.accountId(), ids).stream()
				.collect(Collectors.toMap(CohortProfessor::cohortId, CohortProfessor::role)) : Map.of();
		Set<UUID> studying = enrollments.findCohortIdsWith(user.accountId(), EnrollmentStatus.VALIDATED, ids);
		return found.map(cohort -> CohortView.of(cohort, new CohortAccess(Optional.ofNullable(roles.get(cohort.id())),
				studying.contains(cohort.id()), user.permissions())));
	}

	@Transactional(readOnly = true)
	public CohortView get(AuthenticatedUser user, UUID id) {
		Guarded guarded = guard.require(id, user, CohortAccess::canView);
		return CohortView.of(guarded.cohort(), guarded.access());
	}

	/**
	 * Nace en borrador. Quien la crea queda asignado ({@link CohortAccess#creatorRole}) salvo que ya
	 * venga en la lista, con el papel que diga la lista.
	 */
	@Transactional
	public CohortView create(AuthenticatedUser user, CohortInput input) {
		if (input.courseBaseId() == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la materia de la cohorte.");
		}
		CourseBase base = courseBases.findByIdAndActiveTrue(input.courseBaseId())
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa materia, o está desactivada."));
		List<ProfessorAssignment> professors = new ArrayList<>(input.professors() == null ? List.of() : input.professors());
		boolean creatorListed = professors.stream().anyMatch(p -> p != null && p.accountId().equals(user.accountId()));
		if (!creatorListed) {
			professors.add(new ProfessorAssignment(user.accountId(), CohortAccess.creatorRole(user.permissions())));
		}
		Instant now = time.now();
		Cohort cohort = new Cohort(base, input.startDate(), input.endDate(), input.displayName(),
				new EnrollmentRules(input.enrollmentStartDate(), input.enrollmentDeadline(), input.maxStudents()),
				professors, time.today(), user.accountId(), now);
		professorAccounts.requireTeachers(professors.stream().map(ProfessorAssignment::accountId).toList());
		requireDisplayNameFree(input.displayName(), NO_ID);
		Cohort saved = save(cohort);
		saved.professors().forEach(professor -> events.publishEvent(new ProfessorAssigned(organization(), saved.id(),
				professor.accountId(), professor.role(), now)));
		return CohortView.of(saved, guard.accessTo(saved, user));
	}

	/** Un campo que no viene queda como estaba. */
	@Transactional
	public CohortView update(AuthenticatedUser user, UUID id, CohortChanges changes) {
		Cohort cohort = guard.require(id, user, CohortAccess::canEdit).cohort();
		EnrollmentRules current = cohort.enrollmentRules();
		String displayName = changes.displayName() != null ? changes.displayName() : cohort.displayName();
		if (changes.displayName() != null) {
			requireDisplayNameFree(changes.displayName(), id);
		}
		cohort.edit(or(changes.startDate(), cohort.startDate()), or(changes.endDate(), cohort.endDate()), displayName,
				new EnrollmentRules(or(changes.enrollmentStartDate(), current.opensOn()),
						or(changes.enrollmentDeadline(), current.closesOn()),
						or(changes.maxStudents(), current.maxStudents())),
				user.accountId(), time.now());
		Cohort saved = save(cohort);
		return CohortView.of(saved, guard.accessTo(saved, user));
	}

	/** Borrador a activa, con un código nuevo si no tenía uno propio. */
	@Transactional
	public CohortView activate(AuthenticatedUser user, UUID id) {
		Cohort cohort = guard.require(id, user, CohortAccess::canManage).cohort();
		String code = cohort.invitationCode() != null ? null : freeGeneratedCode(id);
		Instant now = time.now();
		cohort.activate(code, user.accountId(), now);
		Cohort saved = save(cohort);
		events.publishEvent(new CohortActivated(organization(), saved.id(), now));
		return CohortView.of(saved, guard.accessTo(saved, user));
	}

	/**
	 * Baja lógica, en cualquier estado: deja de verse y libera su nombre y su código. Sus archivos ya no los puede bajar
	 * nadie: quedan anotados como los de una sección borrada, con la cohorte tomada para que no entre otro en el medio.
	 */
	@Transactional
	public void delete(AuthenticatedUser user, UUID id) {
		Cohort cohort = guard.requireLocked(id, user, CohortAccess::canManage).cohort();
		Instant now = time.now();
		for (CourseContent content : contents.findByCohortIdOrderByPositionAscIdAsc(id)) {
			if (content.kind() == ContentKind.FILE) {
				deletedFiles.save(DeletedFile.of(content, now));
				contents.delete(content);
			}
		}
		cohort.delete(user.accountId(), now);
		save(cohort);
	}

	@Transactional
	public CohortView regenerateCode(AuthenticatedUser user, UUID id) {
		Cohort cohort = guard.require(id, user, CohortAccess::canEdit).cohort();
		requireNotArchived(cohort);
		cohort.changeInvitationCode(freeGeneratedCode(id), user.accountId(), time.now());
		Cohort saved = save(cohort);
		return CohortView.of(saved, guard.accessTo(saved, user));
	}

	/** Un código propio: de 1 a 20 letras, dígitos, {@code -} o {@code _}; se guarda en mayúsculas. */
	@Transactional
	public CohortView changeCode(AuthenticatedUser user, UUID id, String rawCode) {
		Cohort cohort = guard.require(id, user, CohortAccess::canEdit).cohort();
		String code = InvitationCodes.normalize(rawCode).orElseThrow(() -> new ProblemException(
				ProblemType.VALIDATION_ERROR, "El código lleva de 1 a " + InvitationCodes.MAX_LENGTH
						+ " letras sin tilde, dígitos, guiones o guiones bajos."));
		requireNotArchived(cohort);
		if (cohorts.existsByInvitationCodeAndActiveTrueAndStatusInAndIdNot(code, LIVE, id)) {
			throw new ProblemException(ProblemType.CONFLICT, "Otra cohorte ya usa ese código.");
		}
		cohort.changeInvitationCode(code, user.accountId(), time.now());
		Cohort saved = save(cohort);
		return CohortView.of(saved, guard.accessTo(saved, user));
	}

	@Transactional(readOnly = true)
	public List<ProfessorView> professors(AuthenticatedUser user, UUID id) {
		Cohort cohort = guard.require(id, user, CohortAccess::canSeeProfessors).cohort();
		List<CohortProfessor> professors = cohort.professors();
		Map<UUID, AccountSummary> accounts = professorAccounts.teachingById(
				professors.stream().map(CohortProfessor::accountId).toList());
		return professors.stream().filter(professor -> accounts.containsKey(professor.accountId()))
				.map(professor -> view(professor, accounts.get(professor.accountId()))).toList();
	}

	@Transactional
	public ProfessorView assign(AuthenticatedUser user, UUID id, ProfessorAssignment professor) {
		Cohort cohort = guard.require(id, user, CohortAccess::canManage).cohort();
		professorAccounts.requireTeachers(List.of(professor.accountId()));
		Instant now = time.now();
		cohort.assign(professor, user.accountId(), now);
		save(cohort);
		events.publishEvent(new ProfessorAssigned(organization(), id, professor.accountId(), professor.role(), now));
		return professorView(cohort, professor.accountId());
	}

	/** Cambiar el papel no publica evento: el plan no lo prevé y nadie lo escucha todavía. */
	@Transactional
	public ProfessorView changeRole(AuthenticatedUser user, UUID id, UUID accountId, StaffRole role) {
		Cohort cohort = guard.require(id, user, CohortAccess::canManage).cohort();
		cohort.changeRole(accountId, role, user.accountId(), time.now());
		save(cohort);
		return professorView(cohort, accountId);
	}

	@Transactional
	public void unassign(AuthenticatedUser user, UUID id, UUID accountId) {
		Cohort cohort = guard.require(id, user, CohortAccess::canManage).cohort();
		Instant now = time.now();
		cohort.unassign(accountId, user.accountId(), now);
		save(cohort);
		events.publishEvent(new ProfessorUnassigned(organization(), id, accountId, now));
	}

	private ProfessorView professorView(Cohort cohort, UUID accountId) {
		CohortProfessor professor = cohort.professors().stream().filter(p -> p.accountId().equals(accountId))
				.findFirst().orElseThrow();
		return view(professor, professorAccounts.byId(List.of(accountId)).get(accountId));
	}

	private static ProfessorView view(CohortProfessor professor, AccountSummary account) {
		return new ProfessorView(professor.accountId(), account == null ? null : account.firstNames(),
				account == null ? null : account.lastNames(), account == null ? null : account.email(), professor.role(),
				professor.createdAt());
	}

	/** Uno al azar que ninguna cohorte viva tenga. Con 32^10 combinaciones, repetir diez veces no pasa. */
	private String freeGeneratedCode(UUID cohortId) {
		for (int attempt = 0; attempt < CODE_ATTEMPTS; attempt++) {
			String candidate = InvitationCodes.generate(random);
			if (!cohorts.existsByInvitationCodeAndActiveTrueAndStatusInAndIdNot(candidate, LIVE, cohortId)) {
				return candidate;
			}
		}
		throw new ProblemException(ProblemType.CONCURRENT_MODIFICATION, "No se encontró un código libre. Intente de nuevo.");
	}

	private void requireDisplayNameFree(String displayName, UUID self) {
		String key = NameKeys.of(displayName);
		if (key != null && cohorts.existsByDisplayNameKeyAndActiveTrueAndIdNot(key, self)) {
			throw new ProblemException(ProblemType.NAME_TAKEN, "Ya hay una cohorte con ese nombre.",
					Map.of("field", "displayName"));
		}
	}

	private static void requireNotArchived(Cohort cohort) {
		if (cohort.status() == CohortStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: no se cambia.");
		}
	}

	/**
	 * Un nombre o un código que otra cohorte tomó al mismo tiempo choca contra su índice único: es un
	 * 409. Cualquier otra violación sigue hasta el manejador de errores.
	 */
	private Cohort save(Cohort cohort) {
		try {
			return cohorts.saveAndFlush(cohort);
		} catch (DataIntegrityViolationException e) {
			if (UniqueKeys.violated(e, DISPLAY_NAME_KEY_INDEX)) {
				throw new ProblemException(ProblemType.NAME_TAKEN, "Otra cohorte tomó ese nombre al mismo tiempo.",
						Map.of("field", "displayName"));
			}
			if (UniqueKeys.violated(e, INVITATION_CODE_KEY_INDEX)) {
				throw new ProblemException(ProblemType.CONFLICT,
						"Otra cohorte tomó ese código al mismo tiempo. Intente de nuevo.");
			}
			throw e;
		}
	}

	private static UUID organization() {
		return TenantScope.current().orElseThrow();
	}

	private static <T> T or(T value, T otherwise) {
		return value != null ? value : otherwise;
	}
}
