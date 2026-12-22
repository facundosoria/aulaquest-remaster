package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param token el que llegó en el enlace del correo
 * @param password la clave que elige la persona; su largo lo revisa la política de claves
 */
public record ActivationRequest(@NotBlank @Size(max = 100) String token, @NotBlank String password) {

	/** Sin los valores: el token y la clave no van a ningún log. */
	@Override
	public String toString() {
		return "ActivationRequest[]";
	}
}
