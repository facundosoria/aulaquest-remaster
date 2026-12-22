package com.aulaquest.ai.domain.port;

import java.util.List;

import com.aulaquest.ai.domain.rules.PromptMessage;

/**
 * Lo único que ve el adaptador del proveedor: la instrucción, los mensajes con su rol y la salida máxima. No
 * tiene cuenta, organización ni ningún dato de una persona.
 */
public record ModelPrompt(String instruction, List<PromptMessage> messages, int maxOutputTokens) {

	public ModelPrompt {
		messages = List.copyOf(messages);
	}
}
