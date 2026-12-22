package com.aulaquest.ai.application;

import com.aulaquest.ai.domain.AiOrgSettings;

/**
 * Los ajustes que ve el administrador: los topes que se aplican (nunca más que los techos), el proveedor y el
 * modelo. Nunca la clave, la dirección ni la tarifa.
 */
public record SettingsView(boolean enabled, boolean tutorEnabled, AiOrgSettings.Limits limits, String provider,
		String model, AiOrgSettings.Limits ceilings) {
}
