package com.aulaquest.administration.application;

import java.time.Instant;

/**
 * Un ajuste con su valor vigente. {@code value} es texto, objeto o {@code null} (logo y favicon sin
 * imagen), según el ajuste.
 *
 * @param updatedAt {@code null} mientras tenga el valor de fábrica
 */
public record SettingView(String key, String name, Object value, int version, Instant updatedAt) {
}
