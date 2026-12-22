package com.aulaquest.ai.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.ai.application.TutorService;

/** Un turno de la conversación. {@code role}: {@code STUDENT} o {@code TUTOR}. */
public record TutorMessageResponse(UUID id, String role, String text, Instant createdAt) {

	public static TutorMessageResponse of(TutorService.Line line) {
		return new TutorMessageResponse(line.id(), line.role(), line.text(), line.createdAt());
	}

	@Override
	public String toString() {
		return "TutorMessageResponse[" + role + ", texto oculto]";
	}
}
