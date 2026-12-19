package com.aulaquest.courses.api.dto;

import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.domain.FinalStatus;
import com.aulaquest.courses.domain.FinalStatusBatch;

/** @param items de 1 a 500, sin repetir una inscripción */
public record FinalStatusesRequest(List<Item> items) {

	/** @param status {@code PROMOTED}, {@code REGULAR}, {@code NOT_REGULAR} o {@code DROPPED_OUT} */
	public record Item(UUID enrollmentId, FinalStatus status) {
	}

	/** Lo que falte o sobre lo revisa {@link FinalStatusBatch}. */
	public List<FinalStatusBatch.Entry> entries() {
		return items == null ? null
				: items.stream().map(item -> item == null ? null
						: new FinalStatusBatch.Entry(item.enrollmentId(), item.status())).toList();
	}
}
