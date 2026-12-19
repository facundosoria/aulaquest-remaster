package com.aulaquest.administration.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cómo sube la versión de un parámetro y cómo vuelve a fábrica. Sin base. */
class ParameterValueTest {

	private static final UUID ADMIN = UUID.randomUUID();
	private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");

	@Test
	void el_primer_cambio_es_la_version_2_porque_la_1_es_la_de_fabrica() {
		ParameterValue value = new ParameterValue("PAR-13", "5", ADMIN, NOW);

		assertThat(value.version()).isEqualTo(2);
		assertThat(value.valueJson()).isEqualTo("5");
		assertThat(value.hasOwnValue()).isTrue();
		assertThat(value.updatedBy()).isEqualTo(ADMIN);
		assertThat(value.updatedAt()).isEqualTo(NOW);
	}

	@Test
	void cada_cambio_sube_la_version_de_a_uno_aunque_el_valor_sea_el_mismo() {
		ParameterValue value = new ParameterValue("PAR-13", "5", ADMIN, NOW);

		value.change("5", ADMIN, NOW.plusSeconds(1));
		assertThat(value.version()).isEqualTo(3);
		value.change("7", ADMIN, NOW.plusSeconds(2));
		assertThat(value.version()).isEqualTo(4);
		assertThat(value.valueJson()).isEqualTo("7");
		assertThat(value.updatedAt()).isEqualTo(NOW.plusSeconds(2));
	}

	@Test
	void volver_a_fabrica_borra_el_valor_propio_y_sube_la_version() {
		ParameterValue value = new ParameterValue("PAR-13", "5", ADMIN, NOW);
		UUID other = UUID.randomUUID();

		value.backToFactory(other, NOW.plusSeconds(5));

		assertThat(value.hasOwnValue()).isFalse();
		assertThat(value.valueJson()).isNull();
		assertThat(value.version()).isEqualTo(3);
		assertThat(value.updatedBy()).isEqualTo(other);
	}

	@Test
	void sin_valor_propio_no_hay_nada_que_volver_a_fabrica() {
		ParameterValue value = new ParameterValue("PAR-13", "5", ADMIN, NOW);
		value.backToFactory(ADMIN, NOW);

		assertThatThrownBy(() -> value.backToFactory(ADMIN, NOW))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
		assertThat(value.version()).isEqualTo(3);
	}

	@Test
	void despues_de_volver_a_fabrica_la_version_sigue_contando() {
		ParameterValue value = new ParameterValue("PAR-13", "5", ADMIN, NOW);
		value.backToFactory(ADMIN, NOW);

		value.change("9", ADMIN, NOW);

		assertThat(value.version()).isEqualTo(4);
		assertThat(value.valueJson()).isEqualTo("9");
	}

	@Test
	void el_historial_empieza_en_la_version_2_y_el_motivo_es_opcional_hasta_500() {
		assertThat(new ParameterChange("PAR-13", 2, "5", "3", null, ADMIN, NOW).reason()).isEmpty();
		assertThat(new ParameterChange("PAR-13", 2, "5", "3", "x".repeat(500), ADMIN, NOW).reason()).hasSize(500);
		assertThatThrownBy(() -> new ParameterChange("PAR-13", 2, "5", "3", "x".repeat(501), ADMIN, NOW))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ParameterChange("PAR-13", 1, "3", "3", "", ADMIN, NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void un_ajuste_tambien_empieza_en_la_version_2_y_sube_de_a_uno() {
		SettingValue setting = new SettingValue("SYS-03", "\"yyyy-MM-dd\"", ADMIN, NOW);
		assertThat(setting.version()).isEqualTo(2);

		setting.change("null", ADMIN, NOW);

		assertThat(setting.version()).isEqualTo(3);
		assertThat(setting.valueJson()).isEqualTo("null");
	}
}
