package com.aulaquest.practical.domain;

import com.aulaquest.grading.spi.GradingProfile;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** El perfil se guarda con su clave ({@code java21-junit}), no con el nombre de la constante. */
@Converter
class ProfileConverter implements AttributeConverter<GradingProfile, String> {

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
				.orElseThrow(() -> new IllegalStateException("No hay un perfil con la clave " + key + "."));
	}
}
