package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.challenges.domain.GradeRevision;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.port.GradeRevisions;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El historial de las notas de un intento, para su dueño y para quien ve los resultados de la cohorte. */
@Service
public class GradeHistory {

	private final Attempts attempts;
	private final Challenges challenges;
	private final GradeRevisions revisions;
	private final ChallengesGuard guard;

	public GradeHistory(Attempts attempts, Challenges challenges, GradeRevisions revisions, ChallengesGuard guard) {
		this.attempts = attempts;
		this.challenges = challenges;
		this.revisions = revisions;
		this.guard = guard;
	}

	/**
	 * Una revisión. Al dueño no le llegan quién la hizo, lo que no se le pudo recuperar, si había otro intento aprobado
	 * ni el aviso de la nota automática: van en nulo.
	 */
	public record Entry(int revision, GradeRevision.Kind kind, String reason, Instant createdAt, UUID createdBy,
			GradeCorrector.Grade before, GradeCorrector.Grade after, BigDecimal coinsMoved, BigDecimal coinsNotRecovered,
			int xpMoved, int livesMoved, ChallengeResultStatus resultStatus, Boolean otherPassedAttempt) {
	}

	/** La más nueva primero; son como mucho {@value GradeCorrector#MAX_REVISIONS}. 404 si no existe o no puede verlo. */
	@Transactional(readOnly = true)
	public List<Entry> of(AuthenticatedUser user, UUID attemptId) {
		Attempt attempt = attempts.findById(attemptId).orElseThrow(AttemptService::notFound);
		boolean staff = !(attempt.studentId().equals(user.accountId()) && ChallengesAccess.canSeeOwn(user.permissions()));
		if (staff && !guard.of(attempt.cohortId(), user).access().canSeeResults()) {
			throw AttemptService.notFound();
		}
		ChallengeKind kind = challenges.findById(attempt.challengeId()).orElseThrow(ChallengeService::notFound).kind();
		return revisions.findByAttemptIdOrderByNumberDesc(attemptId).stream().map(r -> entry(r, kind, staff)).toList();
	}

	private static Entry entry(GradeRevision revision, ChallengeKind kind, boolean staff) {
		GradeRevision.Mark before = revision.before();
		GradeRevision.Mark after = revision.after();
		GradeRevision.Effect effect = revision.effect();
		return new Entry(revision.number(), revision.kind(), revision.reason(), revision.createdAt(),
				staff ? revision.createdBy() : null,
				new GradeCorrector.Grade(before.score(), before.passed(),
						GradeNotice.of(kind, before.score(), staff, revision.number() > 1)),
				new GradeCorrector.Grade(after.score(), after.passed(), GradeNotice.of(kind, after.score(), staff,
						revision.kind() != GradeRevision.Kind.ANNULMENT || revision.number() > 1)),
				effect.coinsMoved(), staff ? effect.coinsNotRecovered() : null, after.xp() - before.xp(),
				effect.livesMoved(), effect.resultStatus(), staff ? effect.otherPassedAttempt() : null);
	}
}
