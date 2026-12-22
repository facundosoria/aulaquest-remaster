package com.aulaquest.ai.domain.rules;

/**
 * Los datos de quien escribe, para sacarlos de su texto ({@link Redactor}). No viajan al proveedor. Cualquiera
 * puede ser {@code null}. {@code toString} no los muestra, para que no terminen en un log.
 */
public record PersonData(String firstNames, String lastNames, String email, String studentNumber) {

	@Override
	public String toString() {
		return "PersonData[oculto]";
	}
}
