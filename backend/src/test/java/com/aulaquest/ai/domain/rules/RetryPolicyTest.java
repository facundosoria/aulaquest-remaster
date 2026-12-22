package com.aulaquest.ai.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RetryPolicyTest {

	private final RetryPolicy policy = new RetryPolicy(3, Duration.ofMillis(200));

	private static final Duration PLENTY = Duration.ofSeconds(5);

	@ParameterizedTest
	@EnumSource(names = { "CONNECTION", "HTTP_429", "HTTP_5XX" })
	void se_reintenta_hasta_tres_intentos(FailureKind failure) {
		assertThat(policy.retries(failure, 1, PLENTY)).isTrue();
		assertThat(policy.retries(failure, 2, PLENTY)).isTrue();
		assertThat(policy.retries(failure, 3, PLENTY)).isFalse();
	}

	@ParameterizedTest
	@EnumSource(names = { "NOT_CONFIGURED", "TIMEOUT", "HTTP_4XX", "INVALID_REPLY" })
	void lo_demas_no_se_reintenta(FailureKind failure) {
		assertThat(policy.retries(failure, 1, PLENTY)).isFalse();
	}

	@Test
	void solo_si_despues_de_esperar_queda_plazo() {
		assertThat(policy.retries(FailureKind.HTTP_5XX, 1, Duration.ofMillis(201))).isTrue();
		assertThat(policy.retries(FailureKind.HTTP_5XX, 1, Duration.ofMillis(200))).isFalse();
		assertThat(policy.retries(FailureKind.HTTP_5XX, 1, Duration.ofMillis(-1))).isFalse();
	}
}
