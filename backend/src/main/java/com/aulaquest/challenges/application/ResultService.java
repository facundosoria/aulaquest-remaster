package com.aulaquest.challenges.application;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.port.Results;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los resultados: los de un desafío para el personal, con nombre y legajo; los propios del alumno. */
@Service
public class ResultService {

	private static final Sort BY_STUDENT = Sort.by("studentId");

	private final Challenges challenges;
	private final Results results;
	private final ChallengesGuard guard;
	private final CohortRoster roster;
	private final Attempts attempts;

	public ResultService(Challenges challenges, Results results, ChallengesGuard guard, CohortRoster roster,
			Attempts attempts) {
		this.challenges = challenges;
		this.results = results;
		this.guard = guard;
		this.roster = roster;
		this.attempts = attempts;
	}

	/** Una fila por alumno que abrió al menos un intento. Un alumno que ya no cursa aparece sin nombre. */
	@Transactional(readOnly = true)
	public Page<ResultDetails> ofChallenge(AuthenticatedUser user, UUID challengeId, int page, int size) {
		Challenge challenge = challenges.findById(challengeId).orElseThrow(ChallengeService::notFound);
		guard.require(challenge.cohortId(), user, ChallengesAccess::canSeeResults);
		Page<Result> found = results.findByChallengeId(challengeId,
				Pages.request(page, size, BY_STUDENT));
		Map<UUID, RosterStudent> students = roster.validatedStudents(challenge.cohortId()).stream()
				.collect(Collectors.toMap(RosterStudent::accountId, Function.identity()));
		// Los de la página cuya nota que cuenta la puso el docente: esa no lleva el aviso.
		Set<UUID> corrected = attempts
				.findByIdIn(found.stream().map(Result::countedAttemptId).filter(Objects::nonNull).toList()).stream()
				.filter(attempt -> attempt.revision() > 0).map(Attempt::id).collect(Collectors.toSet());
		return found.map(result -> ResultDetails.of(result, students.get(result.studentId()), GradeNotice.of(
				challenge.kind(), result.countedScore(), true, corrected.contains(result.countedAttemptId()))));
	}

	/** Los suyos en la cohorte, aunque ya no la curse. Una cohorte que no existe en su organización, 404. */
	@Transactional(readOnly = true)
	public List<ResultDetails> mine(AuthenticatedUser user, UUID cohortId) {
		guard.of(cohortId, user);
		return results.findByCohortIdAndStudentId(cohortId, user.accountId()).stream()
				.map(result -> ResultDetails.of(result, null, null)).toList();
	}
}
