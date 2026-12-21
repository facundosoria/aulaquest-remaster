package com.aulaquest.market.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * El pedido de una compra. La clave de idempotencia es obligatoria y de hasta 100 caracteres
 * ({@code mkt/dtos/order/PurchaseOrderRequestDto.java:28-47}); es un identificador: se guarda tal cual
 * llega, sin recortar, y se cuenta en caracteres como {@code varchar(100)}.
 */
public final class PurchaseRules {

	public static final int MAX_IDEMPOTENCY_KEY = 100;

	private PurchaseRules() {
	}

	/** La clave tal cual llega: vacía, en blanco o de más de 100 caracteres es 400. */
	public static String idempotencyKey(String raw) {
		if (raw == null || raw.isBlank()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la clave de idempotencia.");
		}
		if (raw.codePointCount(0, raw.length()) > MAX_IDEMPOTENCY_KEY) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"La clave de idempotencia tiene como mucho " + MAX_IDEMPOTENCY_KEY + " caracteres.");
		}
		return raw;
	}
}
