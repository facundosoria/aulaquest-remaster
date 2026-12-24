package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotNull;

/** @param version la que se leyó y se acepta */
public record TermsAcceptanceRequest(@NotNull Integer version) {
}
