package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.aulaquest.challenges.application.GradeCorrector;

/** Corregir una nota. {@code id} lo pone quien llama: repetirlo contesta lo mismo sin cambiar nada. */
public record CorrectionRequest(UUID id, Integer expectedRevision, BigDecimal score, String reason) {

	/** Sin revisión esperada queda en -1, que el servicio rechaza. */
	public GradeCorrector.Command command() {
		return new GradeCorrector.Command(id, expectedRevision == null ? -1 : expectedRevision, score, reason);
	}
}
