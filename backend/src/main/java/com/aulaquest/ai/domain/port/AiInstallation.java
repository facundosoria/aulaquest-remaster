package com.aulaquest.ai.domain.port;

import java.math.BigDecimal;
import java.time.Duration;

import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.rules.RetryPolicy;

/** Lo que la puerta lee de la configuración de la instalación. La clave y la dirección no pasan por acá. */
public interface AiInstallation {

	/** El modelo configurado; {@code null} si no hay. */
	String model();

	/** La tarifa en dólares por 1.000 tokens; cero sin proveedor. */
	BigDecimal usdPer1kTokens();

	int maxOutputTokens();

	/** El plazo de un pedido del tutor, con sus reintentos. */
	Duration tutorTimeout();

	RetryPolicy retryPolicy();

	int breakerMinCalls();

	int breakerFailureRate();

	Duration breakerOpenWait();

	/** Cuántos pedidos pueden estar en curso a la vez en la instalación; el que sobra se rechaza enseguida. */
	int maxConcurrentCalls();

	/** Con cuántas fallas propias en {@link #userFailureWindow} se frena a una persona. */
	int maxUserFailures();

	Duration userFailureWindow();

	/** Lo máximo que una organización puede fijar para cada tope. */
	AiOrgSettings.Limits ceilings();
}
