package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * El tope de acá es del texto como llega; el de 100 caracteres se mide ya normalizado, en la cuenta.
 */
public record RenameRequest(@NotBlank @Size(max = 1000) String firstNames,
		@NotBlank @Size(max = 1000) String lastNames) {
}
