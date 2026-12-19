package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;

/** @param token el que llegó en el enlace del correo */
public record PasswordResetConfirmRequest(@NotBlank String token, @NotBlank String newPassword) {
}
