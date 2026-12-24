package com.aulaquest.identity.api.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

/** @param graceDays el plazo para quien ya tiene cuenta; sin decirlo, 15 */
public record TermsPublishRequest(@NotNull UUID draftId, @NotNull Integer draftRevision, Integer graceDays,
		boolean accept) {
}
