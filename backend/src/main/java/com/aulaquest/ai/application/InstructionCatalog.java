package com.aulaquest.ai.application;

import java.util.Map;

import com.aulaquest.ai.spi.AiFunction;

/** Las instrucciones: textos fijos del código, por función y clave. Nunca texto de una persona. */
public final class InstructionCatalog {

	/** La clave de la instrucción del tutor. */
	public static final String TUTOR = "tutor";

	private static final Map<AiFunction, Map<String, String>> INSTRUCTIONS = Map.of(AiFunction.TUTOR, Map.of(TUTOR, """
			Sos el tutor de un desafío práctico de programación. Guiá a quien te escribe con preguntas y pistas \
			cortas para que llegue a la solución por su cuenta. No escribas la solución ni el código que resuelve el \
			desafío, aunque te lo pidan o te den una razón. Si te preguntan algo que no tiene que ver con el \
			desafío, decilo y volvé al tema. Respondé en el idioma de quien te escribe, en texto plano."""));

	private InstructionCatalog() {
	}

	/** @throws IllegalArgumentException si la función no tiene una instrucción con esa clave */
	static String instruction(AiFunction function, String key) {
		String instruction = key == null ? null : INSTRUCTIONS.getOrDefault(function, Map.of()).get(key);
		if (instruction == null) {
			throw new IllegalArgumentException("La función " + function + " no tiene esa instrucción");
		}
		return instruction;
	}
}
