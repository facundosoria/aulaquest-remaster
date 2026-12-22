package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;

/** @param role el nombre de uno de los cuatro roles */
public record InviteAccountRequest(@NotBlank String email, @NotBlank String firstNames, @NotBlank String lastNames,
		@NotBlank String role) {
}
