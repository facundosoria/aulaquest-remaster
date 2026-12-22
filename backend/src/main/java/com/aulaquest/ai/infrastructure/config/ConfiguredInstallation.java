package com.aulaquest.ai.infrastructure.config;

import java.math.BigDecimal;
import java.time.Duration;

import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.rules.RetryPolicy;

/** {@link AiProperties} vista desde la puerta. */
record ConfiguredInstallation(AiProperties properties, int maxConcurrentCalls, int maxUserFailures,
		Duration userFailureWindow) implements AiInstallation {

	ConfiguredInstallation {
		if (maxConcurrentCalls < 1) {
			throw new IllegalArgumentException("aulaquest.ai.max-concurrent-calls: desde 1");
		}
		if (maxUserFailures < 1 || !userFailureWindow.isPositive()) {
			throw new IllegalArgumentException("aulaquest.ai.user-brake: max-failures desde 1 y window positiva");
		}
	}

	@Override
	public String model() {
		return properties.model();
	}

	@Override
	public BigDecimal usdPer1kTokens() {
		return properties.usdPer1kTokens() == null ? BigDecimal.ZERO : properties.usdPer1kTokens();
	}

	@Override
	public int maxOutputTokens() {
		return properties.maxOutputTokens();
	}

	@Override
	public Duration tutorTimeout() {
		return properties.tutorTimeout();
	}

	@Override
	public RetryPolicy retryPolicy() {
		return new RetryPolicy(properties.retry().maxAttempts(), properties.retry().backoff());
	}

	@Override
	public int breakerMinCalls() {
		return properties.breaker().minCalls();
	}

	@Override
	public int breakerFailureRate() {
		return properties.breaker().failureRate();
	}

	@Override
	public Duration breakerOpenWait() {
		return properties.breaker().openWait();
	}

	@Override
	public AiOrgSettings.Limits ceilings() {
		AiProperties.Ceilings ceilings = properties.ceilings();
		return new AiOrgSettings.Limits(ceilings.orgDailyCalls(), ceilings.orgDailyTokens(), ceilings.orgDailyCostUsd(),
				ceilings.userDailyCalls(), ceilings.userDailyTokens(), ceilings.tutorMessagesPerChallenge());
	}
}
