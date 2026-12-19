package com.aulaquest.economy.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.economy.spi.ItemKind;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ItemTest {

	private static final Instant AHORA = Instant.parse("2027-03-01T12:00:00Z");

	@Test
	void un_escudo_nace_disponible_con_sus_usos_y_su_efecto() {
		Item escudo = item(ItemKind.SHIELD, " Escudo ", 2, null, null);
		assertThat(escudo.status()).isEqualTo(ItemStatus.AVAILABLE);
		assertThat(escudo.name()).isEqualTo("Escudo");
		assertThat(escudo.remainingUses()).isEqualTo(2);
		assertThat(escudo.effect()).isEqualTo("ABSORB_FAILURE");
	}

	@Test
	void un_multiplicador_por_tiempo_lleva_su_multiplicador() {
		Item boost = item(ItemKind.BOOST_XP, "Doble XP", null, 20_160, new BigDecimal("2"));
		assertThat(boost.durationMinutes()).isEqualTo(20_160);
		assertThat(boost.multiplier()).isEqualTo(new BigDecimal("2.00"));
		assertThat(boost.remainingUses()).isNull();
	}

	@Test
	void usos_o_duracion_nunca_los_dos_ni_ninguno() {
		assertThatThrownBy(() -> item(ItemKind.SHIELD, "E", 1, 60, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> item(ItemKind.SHIELD, "E", null, null, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void los_bordes_de_usos_duracion_y_multiplicador() {
		assertThat(item(ItemKind.SHIELD, "E", 99, null, null).uses()).isEqualTo(99);
		assertThatThrownBy(() -> item(ItemKind.SHIELD, "E", 100, null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> item(ItemKind.SHIELD, "E", 0, null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> item(ItemKind.BOOST_XP, "B", null, 20_161, new BigDecimal("2")))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(item(ItemKind.BOOST_COINS, "B", 1, null, new BigDecimal("1.10")).multiplier()).isEqualByComparingTo("1.10");
		assertThat(item(ItemKind.BOOST_COINS, "B", 1, null, new BigDecimal("10.00")).multiplier()).isEqualByComparingTo("10");
		assertThatThrownBy(() -> item(ItemKind.BOOST_COINS, "B", 1, null, new BigDecimal("1.09")))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> item(ItemKind.BOOST_COINS, "B", 1, null, new BigDecimal("1.555")))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> item(ItemKind.BOOST_COINS, "B", 1, null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> item(ItemKind.SHIELD, "E", 1, null, new BigDecimal("2")))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void el_nombre_tiene_de_uno_a_cincuenta_caracteres_tambien_en_hangul() {
		assertThat(item(ItemKind.SHIELD, "한".repeat(50), 1, null, null).name()).hasSize(50);
		assertThatThrownBy(() -> item(ItemKind.SHIELD, "한".repeat(51), 1, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> item(ItemKind.SHIELD, "  ", 1, null, null)).isInstanceOf(IllegalArgumentException.class);
	}

	private static Item item(ItemKind kind, String name, Integer uses, Integer minutes, BigDecimal multiplier) {
		return new Item(UUID.randomUUID(), UUID.randomUUID(), kind, name, uses, minutes, multiplier, ChallengeScope.ALL,
				false, ConsumptionRule.ALWAYS_CONSUME, AHORA);
	}
}
