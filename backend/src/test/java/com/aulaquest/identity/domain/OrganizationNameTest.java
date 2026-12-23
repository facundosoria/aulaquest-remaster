package com.aulaquest.identity.domain;

import java.time.Instant;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El nombre de la organización va en el cuerpo de los correos. */
class OrganizationNameTest {

	private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

	@ParameterizedTest
	@ValueSource(strings = {
			"Escuela N.º 4", "E.E.T. N.° 3", "Escuela N.12", "Colegio 1.ª Junta", "Escuela Nº 5 y Jardín № 2",
			"Instituto \"San José\"", "Instituto “Gral. Güemes”.", "Colegio «Sta. María»", "U.T.N. - F.R.C.",
			"Anexo (turno noche), sede 2", "I.S.F.D. N.º 1: Profesorado", "Escuela 1-001 D'Angelo & Cía.",
			"Col·legi Sant Jordi", "E.E.S. 3/4 – Módulo A+B", "Школа 7", "St. John's School; Annex."})
	void un_nombre_real_de_institucion_se_acepta(String name) {
		assertThat(new Organization("escuela", name, NOW).name()).isEqualTo(name);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"Escuela\nEntrá acá", "Escuela\r\nBcc", "Escuela\tDos", "Escuela\u00a0Dos", "Escuela\u200bDos",
			"Escuela\u3164Dos", "http://sitio", "Ver https://ejemplo", "Ver:algo", "sitio.test", "www.sitio.test",
			"Entrá a sitio.co-m", "Escuela 192.0.2.1", "alguien@sitio", "Sitio．test", "Sitio。test",
			"Sitio․test", "Sitio ⒈test", "Escuela <b>", "Escuela = 1", "Escuela?x", "Escuela #1", "Esc..uela"})
	void lo_que_puede_formar_un_enlace_o_romper_el_correo_se_rechaza(String name) {
		assertThatThrownBy(() -> new Organization("escuela", name, NOW)).isInstanceOf(ProblemException.class);
	}

	@Test
	void el_tope_es_de_160_ya_sin_los_espacios_de_los_bordes() {
		String longest = "Escuela " + "a".repeat(152);

		assertThat(new Organization("escuela", "  " + longest + "  ", NOW).name()).isEqualTo(longest).hasSize(160);
		assertThatThrownBy(() -> new Organization("escuela", longest + "a", NOW))
				.isInstanceOf(ProblemException.class);
	}
}
