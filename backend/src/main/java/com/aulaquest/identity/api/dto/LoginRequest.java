package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;

/** @param organization el nombre corto de la organización */
public record LoginRequest(@NotBlank String organization, @NotBlank String email, @NotBlank String password) {
}
