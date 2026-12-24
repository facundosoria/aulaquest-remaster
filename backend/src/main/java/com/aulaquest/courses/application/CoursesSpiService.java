package com.aulaquest.courses.application;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.Enrollment;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.FinalStatuses;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.courses.spi.StaffMember;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.courses.spi.StudentFinalStatus;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lo que los demás módulos preguntan de {@code courses}: cohortes, quién las cursa y quién las da. */
@Service
public class CoursesSpiService implements CohortDirectory, CohortRoster, CohortMemberships, FinalStatuses {

	private static final Comparator<Cohort> BY_START = Comparator.comparing(Cohort::startDate)
			.thenComparing(Cohort::id);
	private static final Comparator<Enrollment> BY_ARRIVAL = Comparator.comparing(Enrollment::enrolledAt)
			.thenComparing(Enrollment::id);

	private final Cohorts cohorts;
	private final Enrollments enrollments;
	private final AccountDirectory accounts;
	private final ProfessorAccounts professors;

	public CoursesSpiService(Cohorts cohorts, Enrollments enrollments, AccountDirectory accounts,
			ProfessorAccounts professors) {
		this.professors = professors;
		this.cohorts = cohorts;
		this.enrollments = enrollments;
		this.accounts = accounts;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<CohortSummary> find(UUID cohortId) {
		requireOrganization();
		return cohortId == null ? Optional.empty() : cohorts.findByIdAndActiveTrue(cohortId).map(CoursesSpiService::summary);
	}

	@Override
	@Transactional(readOnly = true)
	public List<CohortSummary> active() {
		requireOrganization();
		return cohorts.findByStatusAndActiveTrue(CohortStatus.ACTIVE).stream().sorted(BY_START)
				.map(CoursesSpiService::summary).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, StudentFinalStatus> of(UUID cohortId, Collection<UUID> studentIds) {
		requireOrganization();
		if (cohortId == null || studentIds.isEmpty()) {
			return Map.of();
		}
		return enrollments.findByCohortIdAndAccountIdInAndActiveTrueAndStatus(cohortId, studentIds,
				EnrollmentStatus.VALIDATED).stream().filter(enrollment -> enrollment.finalStatus() != null)
				.collect(Collectors.toMap(Enrollment::accountId,
						enrollment -> StudentFinalStatus.valueOf(enrollment.finalStatus().name())));
	}

	/** El nombre sale de {@code identity}; si la cuenta no apareciera, el alumno sigue en la lista, sin nombre. */
	@Override
	@Transactional(readOnly = true)
	public List<RosterStudent> validatedStudents(UUID cohortId) {
		requireOrganization();
		if (cohortId == null || cohorts.findByIdAndActiveTrue(cohortId).isEmpty()) {
			return List.of();
		}
		List<Enrollment> validated = enrollments.findByCohortIdAndActiveTrueAndStatus(cohortId,
				EnrollmentStatus.VALIDATED).stream().sorted(BY_ARRIVAL).toList();
		return roster(validated);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<RosterStudent> validatedStudent(UUID cohortId, UUID accountId) {
		requireOrganization();
		if (cohortId == null || accountId == null || cohorts.findByIdAndActiveTrue(cohortId).isEmpty()) {
			return Optional.empty();
		}
		return roster(enrollments.findByCohortIdAndAccountIdAndActiveTrueAndStatus(cohortId, accountId,
				EnrollmentStatus.VALIDATED).stream().toList()).stream().findFirst();
	}

	private List<RosterStudent> roster(List<Enrollment> validated) {
		if (validated.isEmpty()) {
			return List.of();
		}
		Map<UUID, AccountSummary> names = accounts.findAll(validated.stream().map(Enrollment::accountId).toList())
				.stream().collect(Collectors.toMap(AccountSummary::id, Function.identity()));
		return validated.stream().map(enrollment -> {
			Optional<AccountSummary> account = Optional.ofNullable(names.get(enrollment.accountId()));
			return new RosterStudent(enrollment.accountId(), account.map(AccountSummary::firstNames).orElse(null),
					account.map(AccountSummary::lastNames).orElse(null), enrollment.studentNumber(),
					enrollment.enrolledAt());
		}).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<StaffRole> staffRole(UUID cohortId, UUID accountId) {
		requireOrganization();
		if (cohortId == null || accountId == null) {
			return Optional.empty();
		}
		return cohorts.findByIdAndActiveTrue(cohortId).flatMap(cohort -> professors.roleIn(cohort, accountId));
	}

	@Override
	@Transactional(readOnly = true)
	public Set<UUID> cohortsWhereStaff(UUID accountId) {
		requireOrganization();
		if (accountId == null) {
			return Set.of();
		}
		Set<UUID> assigned = cohorts.findIdsWhereStaff(accountId);
		return assigned.isEmpty() || !professors.teachesToday(accountId) ? Set.of() : Set.copyOf(assigned);
	}

	@Override
	@Transactional(readOnly = true)
	public List<StaffMember> staff(UUID cohortId) {
		requireOrganization();
		if (cohortId == null) {
			return List.of();
		}
		return professors.counting(cohorts.findStaff(cohortId)).stream()
				.map(assignment -> new StaffMember(assignment.accountId(), assignment.role())).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public Set<UUID> cohortsWhereStudent(UUID accountId) {
		requireOrganization();
		return accountId == null ? Set.of()
				: Set.copyOf(enrollments.findLiveCohortIdsWith(accountId, EnrollmentStatus.VALIDATED));
	}

	@Override
	@Transactional(readOnly = true)
	public boolean isValidatedStudent(UUID cohortId, UUID accountId) {
		requireOrganization();
		return cohortId != null && accountId != null && enrollments
				.existsByCohortIdAndAccountIdAndActiveTrueAndStatus(cohortId, accountId, EnrollmentStatus.VALIDATED);
	}

	/** El bloqueo primero; el estado y la inscripción después, con consultas que leen la base. */
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean confirmStudying(UUID cohortId, UUID accountId) {
		requireOrganization();
		if (cohortId == null || accountId == null || cohorts.findForShareByIdAndActiveTrue(cohortId).isEmpty()) {
			return false;
		}
		return cohorts.findStatusById(cohortId).filter(status -> status != CohortStatus.ARCHIVED).isPresent()
				&& enrollments.existsByCohortIdAndAccountIdAndActiveTrueAndStatus(cohortId, accountId,
						EnrollmentStatus.VALIDATED);
	}

	/** El bloqueo primero; el estado después, con una consulta que lee la base. */
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean confirmOpen(UUID cohortId) {
		requireOrganization();
		if (cohortId == null || cohorts.findForShareByIdAndActiveTrue(cohortId).isEmpty()) {
			return false;
		}
		return cohorts.findStatusById(cohortId).filter(status -> status != CohortStatus.ARCHIVED).isPresent();
	}

	private static CohortSummary summary(Cohort cohort) {
		return new CohortSummary(cohort.id(), cohort.courseBase().id(), cohort.name(), cohort.status(),
				cohort.startDate(), cohort.endDate());
	}

	/** Sin organización el filtro no deja ver nada: devolver vacío escondería un error de programación. */
	private static void requireOrganization() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se consulta courses");
		}
	}
}
