package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param token el código que emitió el comando del servidor
 * @param email el correo nuevo de la cuenta
 */
public record AdminRecoveryRequest(@NotBlank @Size(max = 100) String token, @NotBlank @Size(max = 300) String email,
		@NotBlank @Size(max = 200) String password) {
}
