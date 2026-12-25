package com.aulaquest.challenges.application;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.CourseGrade;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.domain.rules.ResultStatus;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.FinalStatuses;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.courses.spi.StudentFinalStatus;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La planilla: alumnos por desafíos y la nota final, calculada al leer ({@code challenges-notas/plan.md}). La cantidad
 * de consultas no depende de cuántos alumnos ni cuántos desafíos haya.
 *
 * <p>Las celdas salen de los intentos y no de {@code Result}: los de recuperación no cuentan para la nota final
 * ({@code ec/progress/service/ProgressRules.java:263-267}) y el resultado de cada desafío sí los incluye.
 */
@Service
public class GradesheetService {

	/** Las columnas por título, como el viejo ({@code ec/progress/service/CourseGradeQueries.java:790-800}). */
	private static final Comparator<Challenge> BY_TITLE = Comparator
			.comparing(Challenge::title, String.CASE_INSENSITIVE_ORDER).thenComparing(Challenge::id);

	private final Challenges challenges;
	private final Attempts attempts;
	private final ChallengesGuard guard;
	private final CohortRoster roster;
	private final FinalStatuses finalStatuses;

	public GradesheetService(Challenges challenges, Attempts attempts, ChallengesGuard guard, CohortRoster roster,
			FinalStatuses finalStatuses) {
		this.challenges = challenges;
		this.attempts = attempts;
		this.guard = guard;
		this.roster = roster;
		this.finalStatuses = finalStatuses;
	}

	/** Para el personal con papel en la cohorte y el administrador. Los alumnos, en el orden en que se inscribieron. */
	@Transactional(readOnly = true)
	public GradesheetView ofCohort(AuthenticatedUser user, UUID cohortId, int page, int size) {
		guard.require(cohortId, user, ChallengesAccess::canSeeResults);
		Pageable pageable = Pages.request(page, size, Sort.unsorted());
		List<RosterStudent> all = roster.validatedStudents(cohortId);
		List<RosterStudent> shown = all.stream().skip(pageable.getOffset()).limit(pageable.getPageSize()).toList();
		List<Challenge> columns = columns(cohortId, attempts::findTakenChallengeIds);
		Page<GradesheetView.Row> rows = new PageImpl<>(rows(cohortId, columns, shown, true), pageable, all.size());
		return new GradesheetView(columns.stream().map(GradesheetService::column).toList(), rows);
	}

	/** La fila propia del alumno que cursa: la misma regla, sin desafíos que no puede ver y sin el aviso. */
	@Transactional(readOnly = true)
	public GradesheetView.Row mine(AuthenticatedUser user, UUID cohortId) {
		guard.require(cohortId, user, ChallengesAccess::canAttempt);
		RosterStudent self = roster.validatedStudent(cohortId, user.accountId()).orElseThrow(ChallengesGuard::forbidden);
		List<Challenge> columns = columns(cohortId,
				archived -> attempts.findChallengeIdsTakenBy(archived, user.accountId()));
		return rows(cohortId, columns, List.of(self), false).getFirst();
	}

	/** Los publicados, y los archivados que alguien rindió. Un borrador nunca. */
	private List<Challenge> columns(UUID cohortId, Function<List<UUID>, List<UUID>> taken) {
		List<Challenge> found = challenges.findByCohortIdOrderByCreatedAtAscIdAsc(cohortId);
		List<UUID> archived = found.stream().filter(c -> c.status() == ChallengeStatus.ARCHIVED).map(Challenge::id)
				.toList();
		Set<UUID> history = archived.isEmpty() ? Set.of() : Set.copyOf(taken.apply(archived));
		return found.stream()
				.filter(c -> c.status() == ChallengeStatus.PUBLISHED || history.contains(c.id()))
				.sorted(BY_TITLE).toList();
	}

	private List<GradesheetView.Row> rows(UUID cohortId, List<Challenge> columns, List<RosterStudent> students,
			boolean staff) {
		Map<Key, List<Attempt>> found = columns.isEmpty() || students.isEmpty() ? Map.of()
				: attempts.findByChallengeIdInAndStudentIdIn(columns.stream().map(Challenge::id).toList(),
						students.stream().map(RosterStudent::accountId).toList())
						.stream().collect(Collectors.groupingBy(a -> new Key(a.studentId(), a.challengeId())));
		Map<UUID, StudentFinalStatus> statuses = finalStatuses.of(cohortId,
				students.stream().map(RosterStudent::accountId).toList());
		return students.stream()
				.map(student -> row(columns, student, found, statuses.get(student.accountId()), staff)).toList();
	}

	private static GradesheetView.Row row(List<Challenge> columns, RosterStudent student,
			Map<Key, List<Attempt>> found, StudentFinalStatus finalStatus, boolean staff) {
		List<GradesheetView.Cell> cells = columns.stream().map(challenge -> cell(challenge,
				found.getOrDefault(new Key(student.accountId(), challenge.id()), List.of()), staff)).toList();
		CourseGrade grade = CourseGrade.of(java.util.stream.IntStream.range(0, cells.size())
				.mapToObj(i -> new CourseGrade.Cell(columns.get(i).settings().mandatory(), cells.get(i).status(),
						cells.get(i).countedScore(), cells.get(i).gradingPending()))
				.toList());
		return new GradesheetView.Row(student.accountId(), student.firstNames(), student.lastNames(),
				student.studentNumber(), student.enrolledAt(), grade.finalScore(), grade.status(), finalStatus, cells);
	}

	/** Cómo está el alumno en ese desafío, con sus intentos de cualquier estado y tipo. */
	private static GradesheetView.Cell cell(Challenge challenge, List<Attempt> mine, boolean staff) {
		List<Attempt> used = mine.stream().filter(a -> a.kind() == AttemptKind.NORMAL && !a.isAnnulled()
				&& a.status() != AttemptStatus.CANCELLED).toList();
		List<Attempt> graded = used.stream().filter(a -> a.status() == AttemptStatus.GRADED).toList();
		// Algo en corrección frena la nota final, sea del tipo que sea.
		boolean pending = mine.stream().anyMatch(Attempt::isGradingPending);
		CountedAttempt.Graded counted = challenge.settings().countedAttempt().select(graded.stream()
				.map(a -> new CountedAttempt.Graded(a.id(), a.number(), a.score(), Boolean.TRUE.equals(a.passed())))
				.toList()).orElse(null);
		boolean corrected = counted != null
				&& graded.stream().anyMatch(a -> a.id().equals(counted.id()) && a.gradedByTeacher());
		GradeNotice notice = counted == null ? null
				: GradeNotice.of(challenge.kind(), counted.score(), staff, corrected);
		return new GradesheetView.Cell(challenge.id(), staff ? null : challenge.title(),
				staff ? null : challenge.settings().mandatory(), status(challenge, used, graded),
				counted == null ? null : counted.score(), counted == null ? null : counted.id(), used.size(), pending,
				corrected, notice);
	}

	private static CourseGrade.CellStatus status(Challenge challenge, List<Attempt> used, List<Attempt> graded) {
		if (used.isEmpty()) {
			return CourseGrade.CellStatus.NOT_STARTED;
		}
		boolean passed = graded.stream().anyMatch(a -> Boolean.TRUE.equals(a.passed()));
		// Con uno abierto todavía no está resuelto, aunque haya gastado los gratis y juegue una vida.
		if (!passed && used.stream().anyMatch(Attempt::isOpen)) {
			return CourseGrade.CellStatus.IN_PROGRESS;
		}
		return switch (ResultStatus.of(passed, graded.size(), challenge.settings().retries())) {
			case PASSED -> CourseGrade.CellStatus.PASSED;
			case FAILED -> CourseGrade.CellStatus.FAILED;
			case IN_PROGRESS -> CourseGrade.CellStatus.IN_PROGRESS;
		};
	}

	private static GradesheetView.Column column(Challenge challenge) {
		return new GradesheetView.Column(challenge.id(), challenge.title(), challenge.settings().mandatory(),
				challenge.status());
	}

	private record Key(UUID studentId, UUID challengeId) {
	}
}
