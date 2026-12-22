package com.aulaquest.ai.application;

import java.math.BigDecimal;

/** Los ajustes como llegan; {@code null} es un campo que falta. Los revisa {@link SettingsService}. */
public record SettingsInput(Boolean enabled, Boolean tutorEnabled, Integer orgDailyCalls, Long orgDailyTokens,
		BigDecimal orgDailyCostUsd, Integer userDailyCalls, Long userDailyTokens, Integer tutorMessagesPerChallenge) {
}
