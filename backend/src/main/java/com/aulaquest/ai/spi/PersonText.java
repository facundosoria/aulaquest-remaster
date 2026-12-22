package com.aulaquest.ai.spi;

/**
 * Los datos de quien escribe, solo para sacarlos de su texto antes de que salga. No viajan al proveedor.
 * Cualquiera puede ser {@code null}. {@code toString} no los muestra.
 */
public record PersonText(String firstNames, String lastNames, String email, String studentNumber) {

	@Override
	public String toString() {
		return "PersonText[oculto]";
	}
}
