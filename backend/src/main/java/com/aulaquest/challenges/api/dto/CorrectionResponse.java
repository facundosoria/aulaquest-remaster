package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.challenges.spi.ChallengeResultStatus;

/** Lo que hizo una corrección, o lo que haría en la vista previa. */
public record CorrectionResponse(UUID attemptId, int revision, GradeResponse before, GradeResponse after,
		BigDecimal coinsMoved, BigDecimal coinsNotRecovered, int xpMoved, int livesMoved,
		ChallengeResultStatus resultStatus, boolean otherPassedAttempt, boolean finalStatusLoaded) {

	public static CorrectionResponse of(GradeCorrector.Correction done) {
		return new CorrectionResponse(done.attemptId(), done.revision(), GradeResponse.of(done.before()),
				GradeResponse.of(done.after()), done.coinsMoved(), done.coinsNotRecovered(), done.xpMoved(),
				done.livesMoved(), done.resultStatus(), done.otherPassedAttempt(), done.finalStatusLoaded());
	}
}
