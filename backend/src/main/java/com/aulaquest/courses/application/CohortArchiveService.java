package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.courses.spi.CohortArchiveCondition;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.event.CohortArchived;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Archivar una cohorte activa: sin inscripciones pendientes, con la condición final de cada alumno
 * validado, y con lo que pida cada {@link CohortArchiveCondition} de otros módulos. Al archivarse su
 * código queda libre.
 */
@Service
public class CohortArchiveService {

	public static final String PENDING_ENROLLMENTS = "PENDING_ENROLLMENTS";
	public static final String MISSING_FINAL_STATUS = "MISSING_FINAL_STATUS";

	private final Cohorts cohorts;
	private final Enrollments enrollments;
	private final CohortGuard guard;
	private final CoursesTime time;
	private final ApplicationEventPublisher events;
	private final ObjectProvider<CohortArchiveCondition> conditions;

	public CohortArchiveService(Cohorts cohorts, Enrollments enrollments, CohortGuard guard, CoursesTime time,
			ApplicationEventPublisher events, ObjectProvider<CohortArchiveCondition> conditions) {
		this.cohorts = cohorts;
		this.enrollments = enrollments;
		this.guard = guard;
		this.time = time;
		this.events = events;
		this.conditions = conditions;
	}

	/**
	 * Con la cohorte bloqueada: una inscripción o una condición final que llega a la vez espera, y el
	 * archivo cuenta sobre lo que hay.
	 */
	@Transactional
	public CohortView archive(AuthenticatedUser user, UUID cohortId) {
		CohortGuard.Guarded guarded = guard.requireLocked(cohortId, user, CohortAccess::canArchive);
		Cohort cohort = guarded.cohort();
		if (cohort.status() != CohortStatus.ACTIVE) {
			throw new ProblemException(ProblemType.CONFLICT,
					"Solo se archiva una cohorte activa; esta está " + cohort.status() + ".");
		}
		long pending = enrollments.countByCohortIdAndActiveTrueAndStatus(cohortId, EnrollmentStatus.PENDING);
		if (pending > 0) {
			throw blocked(PENDING_ENROLLMENTS, pending, "Inscripciones pendientes de resolver: " + pending + ".");
		}
		long missing = enrollments.countByCohortIdAndActiveTrueAndStatusAndFinalStatusIsNull(cohortId,
				EnrollmentStatus.VALIDATED);
		if (missing > 0) {
			throw blocked(MISSING_FINAL_STATUS, missing, "Alumnos validados sin condición final: " + missing + ".");
		}
		List<CohortArchiveCondition> others = conditions.orderedStream().toList();
		for (CohortArchiveCondition condition : others) {
			Optional<String> reason = condition.blockingReason(cohortId);
			if (reason.isPresent()) {
				throw new ProblemException(ProblemType.COHORT_ARCHIVE_BLOCKED,
						"Otro módulo no deja archivar la cohorte todavía: " + reason.get() + ".",
						Map.of("reason", reason.get()));
			}
		}
		Instant now = time.now();
		cohort.archive(user.accountId(), now);
		Cohort saved = cohorts.saveAndFlush(cohort);
		events.publishEvent(new CohortArchived(TenantScope.current().orElseThrow(), saved.id(), now));
		return CohortView.of(saved, guarded.access());
	}

	private static ProblemException blocked(String reason, long count, String detail) {
		return new ProblemException(ProblemType.COHORT_ARCHIVE_BLOCKED, detail, Map.of("reason", reason, "count", count));
	}
}
