package com.aulaquest.ai.domain.port;

import java.math.BigDecimal;
import java.time.LocalDate;

/** El consumo de un día y una función: sin textos ni personas. {@code failures} son los que no anduvieron. */
public record UsageDay(LocalDate day, String function, Long calls, Long failures, Long inputTokens, Long outputTokens,
		BigDecimal costUsd) {
}
