package com.aulaquest.identity.domain;

import java.time.Instant;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizationTest {

	private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

	@ParameterizedTest
	@ValueSource(strings = {"tup", "escuela-9", "9-de-julio", "a234567890123456789012345678901234567890"})
	void un_nombre_corto_valido_se_acepta(String slug) {
		assertThat(new Organization(slug, "Escuela", NOW).slug()).isEqualTo(slug);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "ab", "-tup", "Tup", "con espacio", "con_guion_bajo", "ñandú",
			"a2345678901234567890123456789012345678901"})
	void un_nombre_corto_invalido_se_rechaza(String slug) {
		assertThatThrownBy(() -> new Organization(slug, "Escuela", NOW)).isInstanceOf(ProblemException.class);
	}

	/** La organización puede forzar o apagar el código por correo; si no dice nada, vale la instalación. */
	@ParameterizedTest
	@CsvSource(value = {"null, true, true", "null, false, false", "true, false, true", "false, true, false"},
			nullValues = "null")
	void el_segundo_factor_de_la_organizacion_le_gana_al_de_la_instalacion(Boolean own, boolean installation,
			boolean expected) {
		Organization organization = new Organization("tup", "Escuela", NOW);
		ReflectionTestUtils.setField(organization, "emailSecondFactor", own);

		assertThat(organization.requiresEmailSecondFactor(installation)).isEqualTo(expected);
	}
}
