package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;

/** @param password clave inicial: quien la recibe tiene que cambiarla al entrar */
public record CreateAccountRequest(@NotBlank String email, @NotBlank String firstNames, @NotBlank String lastNames,
		@NotBlank String password) {
}
