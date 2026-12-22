/**
 * Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities.
 *
 * <p>{@code AiGateway.complete} corre <b>sin transacción</b> y lanza {@code IllegalTransactionStateException} si
 * hay una; rechaza con {@code ai-disabled}, {@code ai-quota-exceeded} o {@code ai-unavailable}
 * ({@code AiProblem}). El actor ({@code AiActor}) es solo para los topes y el consumo: <b>no sale</b> hacia el
 * proveedor.
 */
package com.aulaquest.ai.spi;
