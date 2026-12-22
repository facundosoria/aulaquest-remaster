package com.aulaquest.ai.api.dto;

/** {@code toString} no muestra el texto, para que no termine en un log. */
public record TutorMessageRequest(String message) {

	@Override
	public String toString() {
		return "TutorMessageRequest[texto oculto]";
	}
}
