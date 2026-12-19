package com.aulaquest.economy.api.dto;

import java.util.List;

import com.aulaquest.economy.application.ConceptLine;

/** @param operations {@code CREDIT}, {@code DEBIT} o las dos */
public record ConceptResponse(String concept, String label, List<String> operations) {

	public static ConceptResponse of(ConceptLine line) {
		return new ConceptResponse(line.concept(), line.label(), line.operations());
	}
}
