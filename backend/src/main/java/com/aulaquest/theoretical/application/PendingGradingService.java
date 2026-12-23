package com.aulaquest.theoretical.application;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.theoretical.domain.ManualGrading;
import com.aulaquest.theoretical.domain.TheoreticalAccess;
import com.aulaquest.theoretical.domain.port.ManualGradings;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La lista de intentos de una cohorte que esperan al docente. Sin {@code done_at} quedan también los que se
 * cancelaron sin que {@code theoretical} se enterara; esos no se muestran, y se sacan <b>antes</b> de paginar para
 * no achicar las páginas ni los totales.
 *
 * <p>Las canceladas quedan para siempre, así que se pregunta a {@code challenges} una vez por pedido y por lote, y solo
 * por los intentos que pueden no estar abiertos. Un intento en corrección se cierra de dos maneras: con los puntos del docente (la
 * fila ya los tiene) o cancelado porque el alumno dejó de cursar. Para dejar de cursar hay que retirarlo, y volver es
 * una inscripción nueva: quien cursa con una inscripción anterior a su entrega no dejó de cursar nunca, y su intento
 * sigue abierto.
 */
@Service
public class PendingGradingService {

	private final ManualGradings gradings;
	private final AttemptDirectory attempts;
	private final ChallengeDirectory challenges;
	private final CohortRoster roster;
	private final TheoreticalGuard guard;

	public PendingGradingService(ManualGradings gradings, AttemptDirectory attempts, ChallengeDirectory challenges,
			CohortRoster roster, TheoreticalGuard guard) {
		this.gradings = gradings;
		this.attempts = attempts;
		this.challenges = challenges;
		this.roster = roster;
		this.guard = guard;
	}

	@Transactional(readOnly = true)
	public PageResponse<PendingGrading> list(AuthenticatedUser user, UUID cohortId, UUID challengeId, int page,
			int size) {
		guard.require(cohortId, user, TheoreticalAccess::canReadAttempts);
		Pageable asked = Pages.request(page, size, Sort.unsorted());
		Map<UUID, RosterStudent> studying = roster.validatedStudents(cohortId).stream()
				.collect(Collectors.toMap(RosterStudent::accountId, Function.identity()));
		List<ManualGrading> pending = gradings.findByCohortIdAndDoneAtIsNullOrderBySubmittedAtAscIdAsc(cohortId)
				.stream()
				.filter(row -> challengeId == null || row.challengeId().equals(challengeId))
				.toList();
		Set<UUID> doubtful = pending.stream()
				.filter(row -> !surelyOpen(row, studying.get(row.studentId())))
				.map(ManualGrading::attemptId)
				.collect(Collectors.toSet());
		Set<UUID> closed = closed(doubtful);
		List<ManualGrading> waiting = pending.stream().filter(row -> !closed.contains(row.attemptId())).toList();
		Map<UUID, String> titles = challenges.inCohort(cohortId).stream()
				.collect(Collectors.toMap(ChallengeSummary::id, ChallengeSummary::title));
		List<PendingGrading> items = waiting.stream().skip(asked.getOffset()).limit(asked.getPageSize())
				.map(row -> item(row, titles.get(row.challengeId()), studying.get(row.studentId())))
				.toList();
		return new PageResponse<>(items, page, size, waiting.size());
	}

	private static boolean surelyOpen(ManualGrading row, RosterStudent student) {
		return !row.isGraded() && student != null && !student.enrolledAt().isAfter(row.submittedAt());
	}

	/** De esos, los que no siguen abiertos; uno que {@code challenges} no tiene tampoco. */
	private Set<UUID> closed(Set<UUID> attemptIds) {
		Set<UUID> open = attempts.findAll(attemptIds).stream()
				.filter(a -> a.status() == AttemptStatus.OPEN)
				.map(AttemptView::attemptId)
				.collect(Collectors.toSet());
		return attemptIds.stream().filter(id -> !open.contains(id)).collect(Collectors.toSet());
	}

	private static PendingGrading item(ManualGrading row, String title, RosterStudent student) {
		return new PendingGrading(row.attemptId(), row.challengeId(), title, row.studentId(), name(student),
				row.submittedAt(), row.openQuestions(),
				row.isGraded() ? PendingGrading.State.UNPUBLISHED : PendingGrading.State.PENDING);
	}

	/** Sin nombre si ya no cursa, o si {@code identity} no lo dio. */
	private static String name(RosterStudent student) {
		return student == null || student.firstNames() == null ? null
				: student.firstNames() + " " + student.lastNames();
	}
}
