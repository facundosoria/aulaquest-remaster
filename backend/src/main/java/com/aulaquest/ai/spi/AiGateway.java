package com.aulaquest.ai.spi;

/**
 * La única puerta a los modelos.
 *
 * <p>{@link #complete} <b>corre sin transacción</b>: si quien llama trae una abierta (o un alcance transaccional
 * sin ella), lanza {@code IllegalTransactionStateException}. La llamada al proveedor tarda segundos y no se hace
 * con una conexión de la base tomada. Desde un oyente posterior al commit hay que pasar el pedido a otro hilo.
 */
public interface AiGateway {

	/**
	 * Pide una respuesta para la organización del hilo. {@code actor} es solo para los topes y el consumo.
	 *
	 * @throws com.aulaquest.platform.spi.error.ProblemException con un tipo de {@link AiProblem}:
	 *     {@code ai-disabled}, {@code ai-quota-exceeded} o {@code ai-unavailable}
	 * @throws IllegalArgumentException si el pedido no cumple lo de {@link AiRequest}
	 * @throws IllegalStateException si el hilo no tiene organización
	 */
	AiReply complete(AiActor actor, AiRequest request);
}
