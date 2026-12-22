package com.aulaquest.ai.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.aulaquest.ai.domain.port.UsageDay;

/** Un día (UTC) y una función: llamadas, fallas, tokens y costo estimado. */
public record UsageDayResponse(LocalDate day, String function, long calls, long failures, long inputTokens,
		long outputTokens, BigDecimal costUsd) {

	public static UsageDayResponse of(UsageDay day) {
		return new UsageDayResponse(day.day(), day.function(), day.calls(), day.failures(), day.inputTokens(),
				day.outputTokens(), day.costUsd());
	}
}
