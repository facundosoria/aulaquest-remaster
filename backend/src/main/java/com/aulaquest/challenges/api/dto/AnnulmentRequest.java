package com.aulaquest.challenges.api.dto;

import java.util.UUID;

import com.aulaquest.challenges.application.GradeCorrector;

/** Anular un intento. {@code id} lo pone quien llama: repetirlo contesta lo mismo sin cambiar nada. */
public record AnnulmentRequest(UUID id, Integer expectedRevision, String reason) {

	/** Sin revisión esperada queda en -1, que el servicio rechaza. */
	public GradeCorrector.Command command() {
		return new GradeCorrector.Command(id, expectedRevision == null ? -1 : expectedRevision, null, reason);
	}
}
