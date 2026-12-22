package com.aulaquest.ai.spi;

import java.util.List;

/**
 * Un pedido a un modelo, hecho con piezas. No tiene dónde poner un id de cuenta, un correo ni un nombre: el actor
 * viaja aparte. {@code toString} no muestra los textos.
 *
 * <p>Topes: hasta 10 textos de contexto de hasta 4.000 caracteres y hasta 13 turnos de hasta 8.000 (en code
 * points); el último turno es de la persona. Pasarse, o no tener instrucción, es un error de quien llama
 * ({@code IllegalArgumentException}).
 *
 * @param instructionKey clave de una instrucción fija del código, registrada para esa función; nunca texto de una
 *     persona
 * @param context textos que no son de una persona (un título, etc.); cada uno se junta en un solo renglón; puede ir vacío
 * @param redactWith los datos de quien escribe, para sanear; {@code null} si no hay
 */
public record AiRequest(AiFunction function, String instructionKey, List<String> context, List<AiTurn> turns,
		PersonText redactWith) {

	@Override
	public String toString() {
		return "AiRequest[" + function + ", " + instructionKey + "]";
	}
}
