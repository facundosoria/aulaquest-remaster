package com.aulaquest.administration.api.dto;

import java.time.Instant;

import com.aulaquest.administration.application.SettingView;

/** Un ajuste. {@code value} va como texto, como objeto ({@code SYS-05}) o {@code null} (logo y favicon sin imagen). */
public record SettingResponse(String key, String name, Object value, int version, Instant updatedAt) {

	public static SettingResponse of(SettingView view) {
		return new SettingResponse(view.key(), view.name(), view.value(), view.version(), view.updatedAt());
	}
}
