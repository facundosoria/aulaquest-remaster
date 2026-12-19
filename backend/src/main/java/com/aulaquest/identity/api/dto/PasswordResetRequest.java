package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;

public record PasswordResetRequest(@NotBlank String organization, @NotBlank String email) {
}
