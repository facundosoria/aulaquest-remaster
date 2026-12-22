package com.aulaquest.ai.spi;

/** Un turno de la conversación. {@code toString} no muestra el texto, para que no termine en un log. */
public record AiTurn(Role role, String text) {

	public enum Role {
		PERSON, MODEL
	}

	@Override
	public String toString() {
		return "AiTurn[" + role + ", texto oculto]";
	}
}
