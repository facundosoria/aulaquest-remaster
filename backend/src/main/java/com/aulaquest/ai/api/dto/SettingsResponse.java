package com.aulaquest.ai.api.dto;

import java.math.BigDecimal;

import com.aulaquest.ai.application.SettingsView;
import com.aulaquest.ai.domain.AiOrgSettings;

/** Los ajustes: nunca la clave, la dirección del proveedor ni la tarifa. */
public record SettingsResponse(boolean enabled, boolean tutorEnabled, Limits limits, String provider, String model,
		Limits ceilings) {

	public record Limits(int orgDailyCalls, long orgDailyTokens, BigDecimal orgDailyCostUsd, int userDailyCalls,
			long userDailyTokens, int tutorMessagesPerChallenge) {

		static Limits of(AiOrgSettings.Limits limits) {
			return new Limits(limits.orgDailyCalls(), limits.orgDailyTokens(), limits.orgDailyCostUsd(),
					limits.userDailyCalls(), limits.userDailyTokens(), limits.tutorMessagesPerChallenge());
		}
	}

	public static SettingsResponse of(SettingsView view) {
		return new SettingsResponse(view.enabled(), view.tutorEnabled(), Limits.of(view.limits()), view.provider(),
				view.model(), Limits.of(view.ceilings()));
	}
}
