package com.aulaquest.ai.api.dto;

import java.math.BigDecimal;

import com.aulaquest.ai.application.SettingsInput;

/** Todos los campos son obligatorios: reemplaza los ajustes enteros. */
public record SettingsRequest(Boolean enabled, Boolean tutorEnabled, Limits limits) {

	public record Limits(Integer orgDailyCalls, Long orgDailyTokens, BigDecimal orgDailyCostUsd,
			Integer userDailyCalls, Long userDailyTokens, Integer tutorMessagesPerChallenge) {
	}

	public SettingsInput input() {
		Limits given = limits == null ? new Limits(null, null, null, null, null, null) : limits;
		return new SettingsInput(enabled, tutorEnabled, given.orgDailyCalls(), given.orgDailyTokens(),
				given.orgDailyCostUsd(), given.userDailyCalls(), given.userDailyTokens(),
				given.tutorMessagesPerChallenge());
	}
}
