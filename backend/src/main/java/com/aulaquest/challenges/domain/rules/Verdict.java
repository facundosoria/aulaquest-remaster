package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;

/**
 * Si una nota aprueba: mayor o igual al umbral ({@code ec/attempts/service/AttemptGradingPolicy.java:47-51}).
 */
public final class Verdict {

	private Verdict() {
	}

	public static boolean passed(BigDecimal score, int approvalThreshold) {
		return score.compareTo(BigDecimal.valueOf(approvalThreshold)) >= 0;
	}
}
