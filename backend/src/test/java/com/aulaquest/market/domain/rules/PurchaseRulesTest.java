package com.aulaquest.market.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La clave de idempotencia: obligatoria, hasta 100 caracteres y tal cual llega. */
class PurchaseRulesTest {

	@Test
	void la_clave_llega_hasta_100_caracteres_tambien_de_mas_de_un_byte_y_no_se_recorta() {
		assertThat(PurchaseRules.idempotencyKey("k".repeat(100))).hasSize(100);
		assertThat(PurchaseRules.idempotencyKey("한".repeat(100))).isEqualTo("한".repeat(100));
		assertThat(PurchaseRules.idempotencyKey(" clave ")).isEqualTo(" clave ");
		invalida(() -> PurchaseRules.idempotencyKey("k".repeat(101)));
		invalida(() -> PurchaseRules.idempotencyKey("한".repeat(101)));
	}

	@Test
	void sin_clave_no_se_compra() {
		invalida(() -> PurchaseRules.idempotencyKey(null));
		invalida(() -> PurchaseRules.idempotencyKey(""));
		invalida(() -> PurchaseRules.idempotencyKey("   "));
	}

	private static void invalida(ThrowingCallable call) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
