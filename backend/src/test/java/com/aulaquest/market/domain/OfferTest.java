package com.aulaquest.market.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;
import com.aulaquest.market.domain.rules.UnavailableReason;
import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La oferta cuida su stock: vende una unidad por vez, no vende sin unidades y edita el total contra lo vendido. */
class OfferTest {

	private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
	private static final UUID DOCENTE = UUID.randomUUID();
	private static final Mechanics ESCUDO = new Mechanics(2, null, null, ChallengeScope.PRACTICAL_ONLY, true, null, null);

	@Test
	void nueva_tiene_todo_el_stock_disponible_y_nada_vendido() {
		Offer oferta = escudo(10);
		assertThat(oferta.availableStock()).isEqualTo(10);
		assertThat(oferta.unitsSold()).isZero();
		assertThat(oferta.mechanics()).isEqualTo(ESCUDO);
		assertThat(oferta.unavailableReason(NOW)).isEmpty();
	}

	@Test
	void vender_baja_una_unidad_y_suma_una_venta() {
		Offer oferta = escudo(10);
		oferta.sell();
		assertThat(oferta.availableStock()).isEqualTo(9);
		assertThat(oferta.unitsSold()).isEqualTo(1);
	}

	@Test
	void sin_limite_vende_sin_tocar_el_stock() {
		Offer oferta = escudo(null);
		oferta.sell();
		oferta.sell();
		assertThat(oferta.availableStock()).isNull();
		assertThat(oferta.unitsSold()).isEqualTo(2);
	}

	@Test
	void agotada_no_vende() {
		Offer oferta = escudo(1);
		oferta.sell();
		assertThat(oferta.unavailableReason(NOW)).contains(UnavailableReason.SOLD_OUT);
		assertThatThrownBy(oferta::sell).isInstanceOf(IllegalStateException.class);
		assertThat(oferta.availableStock()).isZero();
		assertThat(oferta.unitsSold()).isEqualTo(1);
	}

	@Test
	void con_10_de_stock_y_3_vendidas_el_total_en_2_no_y_en_5_quedan_2_disponibles() {
		Offer oferta = escudo(10);
		oferta.sell();
		oferta.sell();
		oferta.sell();
		assertThatThrownBy(() -> editarStock(oferta, 2)).isInstanceOf(ProblemException.class);
		assertThat(oferta.totalStock()).isEqualTo(10);
		assertThat(oferta.availableStock()).isEqualTo(7);

		editarStock(oferta, 5);
		assertThat(oferta.totalStock()).isEqualTo(5);
		assertThat(oferta.availableStock()).isEqualTo(2);
	}

	@Test
	void una_sin_limite_puede_pasar_a_tener_limite_contando_lo_vendido_pero_no_al_reves() {
		Offer oferta = escudo(null);
		oferta.sell();
		editarStock(oferta, 4);
		assertThat(oferta.availableStock()).isEqualTo(3);
		assertThatThrownBy(() -> editarStock(oferta, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void desactivada_o_vencida_no_se_compra() {
		Offer oferta = escudo(10);
		oferta.update("Escudo", null, 350, 10, NOW.plusSeconds(60), false, ESCUDO, NOW, DOCENTE);
		assertThat(oferta.unavailableReason(NOW)).contains(UnavailableReason.INACTIVE);
		oferta.update("Escudo", null, 350, 10, NOW.plusSeconds(60), true, ESCUDO, NOW, DOCENTE);
		assertThat(oferta.unavailableReason(NOW.plusSeconds(60))).contains(UnavailableReason.EXPIRED);
		assertThat(oferta.unavailableReason(NOW.plusSeconds(59))).isEmpty();
	}

	@Test
	void la_compra_guarda_el_precio_y_el_nombre_de_la_oferta_al_comprar() {
		Offer oferta = escudo(10);
		ReflectionTestUtils.setField(oferta, "id", UUID.randomUUID());
		Order compra = new Order(UUID.randomUUID(), oferta, "clave", NOW);
		oferta.update("Otro nombre", null, 999, 10, null, true, ESCUDO, NOW, DOCENTE);
		assertThat(compra.price()).isEqualTo(350);
		assertThat(compra.offerName()).isEqualTo("Escudo");
		assertThat(compra.quantity()).isEqualTo(1);
		assertThat(compra.sameRequest(oferta.cohortId(), oferta.id())).isTrue();
		assertThat(compra.sameRequest(oferta.cohortId(), UUID.randomUUID())).isFalse();
		assertThatThrownBy(() -> compra.confirm(UUID.randomUUID(), null, NOW)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void una_compra_de_vidas_no_tiene_item() {
		Offer vida = new Offer(UUID.randomUUID(), "tpl-life-potion", ItemType.LIFE, "Vida", null, 500, null, null, true,
				new Mechanics(null, null, null, null, null, null, 1), NOW, DOCENTE);
		ReflectionTestUtils.setField(vida, "id", UUID.randomUUID());
		Order compra = new Order(UUID.randomUUID(), vida, "clave", NOW);
		assertThatThrownBy(() -> compra.confirm(UUID.randomUUID(), UUID.randomUUID(), NOW))
				.isInstanceOf(IllegalArgumentException.class);
		compra.confirm(UUID.randomUUID(), null, NOW.plusSeconds(1));
		assertThat(compra.createdAt()).isEqualTo(NOW.plusSeconds(1));
	}

	private static Offer escudo(Integer stock) {
		return new Offer(UUID.randomUUID(), "tpl-shield-base", ItemType.SHIELD, "Escudo", null, 350, stock, null, true,
				ESCUDO, NOW, DOCENTE);
	}

	private static void editarStock(Offer oferta, Integer total) {
		oferta.update(oferta.name(), oferta.description(), oferta.price(), total, oferta.expiresAt(), oferta.active(),
				oferta.mechanics(), NOW, DOCENTE);
	}
}
