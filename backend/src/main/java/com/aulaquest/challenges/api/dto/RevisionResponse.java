package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.application.GradeHistory;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Un cambio de nota del historial. {@code createdBy}, {@code coinsNotRecovered} y {@code otherPassedAttempt} son del
 * personal: al dueño del intento no le llegan.
 */
public record RevisionResponse(int revision, String kind, String reason, Instant createdAt,
		@JsonInclude(JsonInclude.Include.NON_NULL) UUID createdBy, GradeResponse before, GradeResponse after,
		BigDecimal coinsMoved, @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal coinsNotRecovered, int xpMoved,
		int livesMoved, ChallengeResultStatus resultStatus,
		@JsonInclude(JsonInclude.Include.NON_NULL) Boolean otherPassedAttempt) {

	public static RevisionResponse of(GradeHistory.Entry entry) {
		return new RevisionResponse(entry.revision(), entry.kind().name(), entry.reason(), entry.createdAt(),
				entry.createdBy(), GradeResponse.of(entry.before()), GradeResponse.of(entry.after()), entry.coinsMoved(),
				entry.coinsNotRecovered(), entry.xpMoved(), entry.livesMoved(), entry.resultStatus(),
				entry.otherPassedAttempt());
	}
}
