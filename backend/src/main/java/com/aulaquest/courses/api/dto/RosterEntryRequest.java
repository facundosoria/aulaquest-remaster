package com.aulaquest.courses.api.dto;

/** Una persona que se agrega a la lista. Qué sirve de cada dato lo dice {@code RosterCsv}, como en el archivo. */
public record RosterEntryRequest(String email, String firstNames, String lastNames, String studentNumber) {

	/** Sin los datos de la persona: registrar este record no tiene que escribirlos. */
	@Override
	public String toString() {
		return "RosterEntryRequest";
	}
}
