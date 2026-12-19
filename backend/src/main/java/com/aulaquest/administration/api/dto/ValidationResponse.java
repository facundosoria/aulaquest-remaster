package com.aulaquest.administration.api.dto;

import java.util.List;

import com.aulaquest.administration.application.ValidationView;

/** {@code errors} vacío cuando el valor se acepta. */
public record ValidationResponse(boolean valid, List<FieldError> errors) {

	public record FieldError(String field, String message) {
	}

	public static ValidationResponse of(ValidationView view) {
		return new ValidationResponse(view.valid(),
				view.errors().stream().map(error -> new FieldError(error.field(), error.message())).toList());
	}
}
