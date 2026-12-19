package com.aulaquest.courses.api.dto;

import java.util.List;

import com.aulaquest.courses.application.EnrollmentView;

/** Las inscripciones del lote, ya con su condición final, en el orden del pedido. */
public record FinalStatusesResponse(List<EnrollmentResponse> items) {

	public static FinalStatusesResponse of(List<EnrollmentView> views) {
		return new FinalStatusesResponse(views.stream().map(EnrollmentResponse::of).toList());
	}
}
