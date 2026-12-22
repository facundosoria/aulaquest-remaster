package com.aulaquest.ai.domain.rules;

import java.util.Objects;

/** Un turno de la conversación: lo que escribió la persona o lo que respondió el modelo. */
public record PromptMessage(Role role, String text) {

	public enum Role {
		PERSON, MODEL
	}

	public PromptMessage {
		Objects.requireNonNull(role, "Falta quién habla");
		Objects.requireNonNull(text, "Falta el texto del turno");
	}
}
