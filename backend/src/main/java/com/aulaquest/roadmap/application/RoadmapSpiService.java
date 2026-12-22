package com.aulaquest.roadmap.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeResults;
import com.aulaquest.challenges.spi.StudentChallengeResult;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.roadmap.domain.XpCredit;
import com.aulaquest.roadmap.domain.port.XpCreditLedger;
import com.aulaquest.roadmap.spi.ProgressView;
import com.aulaquest.roadmap.spi.StudentProgress;
import com.aulaquest.roadmap.spi.XpCredits;
import com.aulaquest.roadmap.spi.XpReceipt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lo que {@code roadmap} ofrece a otros módulos ({@code roadmap.spi}). */
@Service
public class RoadmapSpiService implements StudentProgress, XpCredits {

	private final XpCreditLedger ledger;
	private final ChallengeResults results;
	private final CohortDirectory cohorts;
	private final CohortMemberships memberships;
	private final ProgressService progress;
	private final Clock clock;

	RoadmapSpiService(XpCreditLedger ledger, ChallengeResults results, CohortDirectory cohorts,
			CohortMemberships memberships, ProgressService progress, Clock clock) {
		this.ledger = ledger;
		this.results = results;
		this.cohorts = cohorts;
		this.memberships = memberships;
		this.progress = progress;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public ProgressView of(UUID cohortId, UUID studentId) {
		requireTenant();
		requireCohort(cohortId);
		long challengeXp = challengeXp(cohortId, studentId);
		var xp = progress.xp(challengeXp, cohortId, studentId);
		return new ProgressView(cohortId, studentId, xp.challenges(), xp.credited(), xp.total(),
				progress.level(xp.total()).level());
	}

	/**
	 * Revisa los datos, la cohorte y que el alumno la curse; si la referencia ya está, devuelve ese crédito (o 409 si
	 * es otro); si no, guarda con la hora de después de leer. No bloquea: quien llama tiene bloqueada su referencia
	 * ({@link XpCredits}), y el único de la tabla es el respaldo.
	 */
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public XpReceipt credit(com.aulaquest.roadmap.spi.XpCredit credit) {
		requireTenant();
		if (credit == null || credit.cohortId() == null || credit.studentId() == null || credit.source() == null
				|| credit.referenceId() == null) {
			throw new IllegalArgumentException("Un crédito de XP lleva cohorte, alumno, origen y referencia");
		}
		if (credit.xp() < XpCredit.MIN_XP || credit.xp() > XpCredit.MAX_XP) {
			throw new IllegalArgumentException(
					"La XP acreditada va de " + XpCredit.MIN_XP + " a " + XpCredit.MAX_XP + ": " + credit.xp());
		}
		requireCohort(credit.cohortId());
		if (!memberships.isValidatedStudent(credit.cohortId(), credit.studentId())) {
			throw new ProblemException(ProblemType.STUDENT_NOT_ENROLLED, "El alumno no cursa la cohorte.");
		}
		Optional<XpCredit> existing = ledger.findBySourceAndReferenceId(credit.source(), credit.referenceId());
		if (existing.isPresent()) {
			if (!existing.get().sameAs(credit.cohortId(), credit.studentId(), credit.xp())) {
				throw new ProblemException(ProblemType.XP_CREDIT_MISMATCH,
						"Esa referencia ya se acreditó con otros datos.");
			}
			return receipt(existing.get(), true);
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		XpCredit saved = ledger.saveAndFlush(new XpCredit(credit.cohortId(), credit.studentId(), credit.source(),
				credit.referenceId(), credit.xp(), now));
		return receipt(saved, false);
	}

	private XpReceipt receipt(XpCredit credit, boolean repeated) {
		long total = challengeXp(credit.cohortId(), credit.studentId())
				+ ledger.sumXp(credit.cohortId(), credit.studentId());
		return new XpReceipt(credit.id(), total, repeated);
	}

	private long challengeXp(UUID cohortId, UUID studentId) {
		return results.ofStudent(cohortId, studentId).stream().mapToLong(StudentChallengeResult::xpAwarded).sum();
	}

	private void requireCohort(UUID cohortId) {
		if (cohortId == null || cohorts.find(Objects.requireNonNull(cohortId)).isEmpty()) {
			throw new ProblemException(ProblemType.NOT_FOUND, "No existe esa cohorte.");
		}
	}

	private static void requireTenant() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("roadmap.spi se usa con una organización en el hilo");
		}
	}
}
