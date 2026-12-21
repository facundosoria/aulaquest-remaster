package com.aulaquest.market.domain.rules;

import java.math.BigDecimal;
import java.time.Instant;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los límites de una oferta en el borde y la lista de lo permitido por tipo (criterio 2 de la spec). */
class OfferRulesTest {

	private static final String HANGUL = "한";
	private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

	private static final Mechanics SHIELD = new Mechanics(2, null, null, ChallengeScope.PRACTICAL_ONLY, true, null, null);
	private static final Mechanics BOOST_XP = new Mechanics(null, 120, new BigDecimal("1.50"), ChallengeScope.ALL, true,
			null, null);
	private static final Mechanics BOOST_COINS = new Mechanics(3, null, new BigDecimal("2.00"), ChallengeScope.ALL, true,
			ConsumptionRule.CONSUME_ON_PASS_ONLY, null);
	private static final Mechanics LIFE = new Mechanics(null, null, null, null, null, null, 1);

	@Test
	void el_nombre_se_recorta_y_cuenta_caracteres_hasta_50_tambien_en_hangul() {
		assertThat(OfferRules.name("  " + "a".repeat(50) + "  ")).hasSize(50);
		assertThat(OfferRules.name(HANGUL.repeat(50))).isEqualTo(HANGUL.repeat(50));
		// Un emoji son dos char y un solo carácter.
		assertThat(OfferRules.name("😀".repeat(50))).hasSize(100);
		invalido(() -> OfferRules.name("a".repeat(51)));
		invalido(() -> OfferRules.name(HANGUL.repeat(51)));
		invalido(() -> OfferRules.name("   "));
		invalido(() -> OfferRules.name(null));
	}

	@Test
	void la_descripcion_es_opcional_y_llega_hasta_500_caracteres() {
		assertThat(OfferRules.description(null)).isNull();
		assertThat(OfferRules.description("  ")).isNull();
		assertThat(OfferRules.description(HANGUL.repeat(500))).isEqualTo(HANGUL.repeat(500));
		assertThat(OfferRules.description(" texto ")).isEqualTo("texto");
		invalido(() -> OfferRules.description("a".repeat(501)));
		invalido(() -> OfferRules.description(HANGUL.repeat(501)));
	}

	@Test
	void el_precio_va_de_1_a_999999() {
		assertThat(OfferRules.price(1)).isEqualTo(1);
		assertThat(OfferRules.price(999_999)).isEqualTo(999_999);
		invalido(() -> OfferRules.price(0));
		invalido(() -> OfferRules.price(1_000_000));
		invalido(() -> OfferRules.price(null));
	}

	@Test
	void el_stock_va_de_1_a_500_o_sin_limite() {
		assertThat(OfferRules.totalStock(null)).isNull();
		assertThat(OfferRules.totalStock(1)).isEqualTo(1);
		assertThat(OfferRules.totalStock(500)).isEqualTo(500);
		invalido(() -> OfferRules.totalStock(501));
		invalido(() -> OfferRules.totalStock(0));
	}

	@Test
	void el_vencimiento_es_futuro() {
		assertThat(OfferRules.expiresAt(null, NOW)).isNull();
		assertThat(OfferRules.expiresAt(NOW.plusMillis(1), NOW)).isEqualTo(NOW.plusMillis(1));
		invalido(() -> OfferRules.expiresAt(NOW, NOW));
		invalido(() -> OfferRules.expiresAt(NOW.minusSeconds(1), NOW));
	}

	@Test
	void el_multiplicador_va_de_1_10_a_10_00_con_dos_decimales() {
		assertThat(boost(new BigDecimal("1.10")).multiplier()).isEqualByComparingTo("1.10");
		assertThat(boost(new BigDecimal("10.00")).multiplier()).isEqualByComparingTo("10.00");
		assertThat(boost(new BigDecimal("10")).multiplier()).isEqualTo(new BigDecimal("10.00"));
		invalido(() -> boost(new BigDecimal("1.09")));
		invalido(() -> boost(new BigDecimal("10.01")));
		invalido(() -> boost(new BigDecimal("1.105")));
	}

	@Test
	void sin_pedido_copia_la_plantilla() {
		assertThat(OfferRules.mechanics(ItemType.SHIELD, SHIELD, Mechanics.NONE)).isEqualTo(SHIELD);
		assertThat(OfferRules.mechanics(ItemType.BOOST_XP, BOOST_XP, Mechanics.NONE)).isEqualTo(BOOST_XP);
		assertThat(OfferRules.mechanics(ItemType.BOOST_COINS, BOOST_COINS, Mechanics.NONE)).isEqualTo(BOOST_COINS);
		assertThat(OfferRules.mechanics(ItemType.LIFE, LIFE, Mechanics.NONE)).isEqualTo(LIFE);
	}

	@Test
	void un_campo_que_no_es_del_tipo_se_rechaza() {
		invalido(() -> OfferRules.mechanics(ItemType.SHIELD, SHIELD, new Mechanics(null, null, null, null, null, null, 1)));
		invalido(() -> OfferRules.mechanics(ItemType.SHIELD, SHIELD,
				new Mechanics(null, null, new BigDecimal("2.00"), null, null, null, null)));
		invalido(() -> OfferRules.mechanics(ItemType.SHIELD, SHIELD, new Mechanics(null, 60, null, null, null, null, null)));
		invalido(() -> OfferRules.mechanics(ItemType.SHIELD, SHIELD,
				new Mechanics(null, null, null, null, null, ConsumptionRule.ALWAYS_CONSUME, null)));
		invalido(() -> OfferRules.mechanics(ItemType.LIFE, LIFE, new Mechanics(2, null, null, null, null, null, null)));
		invalido(() -> OfferRules.mechanics(ItemType.LIFE, LIFE,
				new Mechanics(null, null, null, ChallengeScope.ALL, null, null, null)));
		invalido(() -> OfferRules.mechanics(ItemType.BOOST_XP, BOOST_XP, new Mechanics(null, null, null, null, null, null, 1)));
		assertThat(OfferRules.allowed(ItemType.LIFE)).containsExactly(MechanicsField.LIVES_GRANTED);
		assertThat(OfferRules.allowed(ItemType.SHIELD)).containsExactlyInAnyOrder(MechanicsField.USES,
				MechanicsField.CHALLENGE_SCOPE, MechanicsField.USABLE_IN_EXAMS);
	}

	@Test
	void un_multiplicador_con_duracion_y_evaluaciones_a_la_vez_se_rechaza() {
		invalido(() -> OfferRules.mechanics(ItemType.BOOST_XP, BOOST_XP, new Mechanics(3, 60, null, null, null, null, null)));
	}

	@Test
	void pedir_evaluaciones_saca_la_duracion_de_la_plantilla_y_al_reves() {
		Mechanics porEvaluaciones = OfferRules.mechanics(ItemType.BOOST_XP, BOOST_XP,
				new Mechanics(5, null, null, null, null, ConsumptionRule.ALWAYS_CONSUME, null));
		assertThat(porEvaluaciones.uses()).isEqualTo(5);
		assertThat(porEvaluaciones.durationMinutes()).isNull();
		assertThat(porEvaluaciones.consumptionRule()).isEqualTo(ConsumptionRule.ALWAYS_CONSUME);

		Mechanics porTiempo = OfferRules.mechanics(ItemType.BOOST_COINS, BOOST_COINS,
				new Mechanics(null, 20_160, null, null, null, null, null));
		assertThat(porTiempo.uses()).isNull();
		assertThat(porTiempo.durationMinutes()).isEqualTo(20_160);
	}

	@Test
	void los_rangos_de_la_mecanica_en_el_borde() {
		assertThat(OfferRules.mechanics(ItemType.SHIELD, SHIELD, uses(99)).uses()).isEqualTo(99);
		assertThat(OfferRules.mechanics(ItemType.SHIELD, SHIELD, uses(1)).uses()).isEqualTo(1);
		invalido(() -> OfferRules.mechanics(ItemType.SHIELD, SHIELD, uses(100)));
		invalido(() -> OfferRules.mechanics(ItemType.SHIELD, SHIELD, uses(0)));
		invalido(() -> OfferRules.mechanics(ItemType.BOOST_XP, BOOST_XP, new Mechanics(null, 20_161, null, null, null, null, null)));
		invalido(() -> OfferRules.mechanics(ItemType.BOOST_XP, BOOST_XP, new Mechanics(null, 0, null, null, null, null, null)));
		assertThat(OfferRules.mechanics(ItemType.LIFE, LIFE, lives(10)).livesGranted()).isEqualTo(10);
		invalido(() -> OfferRules.mechanics(ItemType.LIFE, LIFE, lives(11)));
		invalido(() -> OfferRules.mechanics(ItemType.LIFE, LIFE, lives(0)));
	}

	@Test
	void falta_un_campo_obligatorio_del_tipo() {
		invalido(() -> OfferRules.mechanics(ItemType.SHIELD, new Mechanics(2, null, null, null, true, null, null),
				Mechanics.NONE));
		invalido(() -> OfferRules.mechanics(ItemType.BOOST_XP, new Mechanics(null, 60, null, ChallengeScope.ALL, true,
				null, null), Mechanics.NONE));
		invalido(() -> OfferRules.mechanics(ItemType.LIFE, Mechanics.NONE, Mechanics.NONE));
	}

	@Test
	void no_se_compra_desactivada_vencida_ni_agotada_en_ese_orden() {
		assertThat(OfferRules.unavailable(true, null, null, NOW)).isEmpty();
		assertThat(OfferRules.unavailable(true, NOW.plusSeconds(1), 1, NOW)).isEmpty();
		assertThat(OfferRules.unavailable(false, NOW, 0, NOW)).contains(UnavailableReason.INACTIVE);
		assertThat(OfferRules.unavailable(true, NOW, 0, NOW)).contains(UnavailableReason.EXPIRED);
		assertThat(OfferRules.unavailable(true, null, 0, NOW)).contains(UnavailableReason.SOLD_OUT);
	}

	private static Mechanics boost(BigDecimal multiplier) {
		return OfferRules.mechanics(ItemType.BOOST_XP, BOOST_XP, new Mechanics(null, null, multiplier, null, null, null, null));
	}

	private static Mechanics uses(int uses) {
		return new Mechanics(uses, null, null, null, null, null, null);
	}

	private static Mechanics lives(int lives) {
		return new Mechanics(null, null, null, null, null, null, lives);
	}

	private static void invalido(ThrowingCallable call) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
