package com.aulaquest.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.aulaquest.ai.domain.rules.FailureKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UsageRecordTest {

	private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

	/** Un carácter de 4 bytes y dos {@code char}. */
	private static final String WIDE = "\uD835\uDC00";

	private static UsageRecord.Entry entry(UsageRecord.Outcome outcome, FailureKind failure, String provider,
			String model) {
		return new UsageRecord.Entry("TUTOR", UUID.randomUUID(), outcome, failure, 1, 10, 5, BigDecimal.ZERO, 20,
				provider, model);
	}

	@Test
	void el_proveedor_y_el_modelo_se_cortan_en_su_columna_sin_partir_un_caracter() {
		UsageRecord record = new UsageRecord(entry(UsageRecord.Outcome.OK, null,
				WIDE.repeat(UsageRecord.MAX_PROVIDER + 1), WIDE.repeat(UsageRecord.MAX_MODEL + 1)), NOW);

		assertThat(record.provider()).isEqualTo(WIDE.repeat(40));
		assertThat(record.model()).isEqualTo(WIDE.repeat(100));
	}

	@ParameterizedTest
	@ValueSource(strings = { "2026-12-22T00:00:00Z", "2026-12-22T23:59:59.999Z" })
	void el_dia_es_el_de_utc(String instant) {
		UsageRecord record = new UsageRecord(entry(UsageRecord.Outcome.OK, null, "none", null), Instant.parse(instant));

		assertThat(record.day()).isEqualTo(LocalDate.of(2026, 12, 22));
	}

	@Test
	void un_pedido_que_anduvo_no_lleva_falla() {
		assertThatIllegalArgumentException().isThrownBy(
				() -> new UsageRecord(entry(UsageRecord.Outcome.OK, FailureKind.TIMEOUT, "none", null), NOW));
	}
}
