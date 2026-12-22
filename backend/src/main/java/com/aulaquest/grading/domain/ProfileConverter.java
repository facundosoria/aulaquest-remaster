package com.aulaquest.grading.domain;

import com.aulaquest.grading.spi.GradingProfile;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** El perfil se guarda por su clave ({@code java21-junit}), que es lo que entiende el worker, y no por el nombre del enum. */
@Converter
public class ProfileConverter implements AttributeConverter<GradingProfile, String> {

	@Override
	public String convertToDatabaseColumn(GradingProfile profile) {
		return profile == null ? null : profile.key();
	}

	@Override
	public GradingProfile convertToEntityAttribute(String key) {
		if (key == null) {
			return null;
		}
		return GradingProfile.byKey(key)
				.orElseThrow(() -> new IllegalStateException("Perfil desconocido en la base: " + key));
	}
}
