package com.aulaquest.identity.api.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param email el de la cuenta que se da de baja, escrito a mano
 * @param challengeId con {@code code}, solo si la organización pide el segundo factor: salen de un login propio
 */
public record DeactivationRequest(@NotBlank @Size(max = 200) String currentPassword,
		@NotBlank @Size(max = 255) String email, UUID challengeId, @Size(max = 20) String code) {
}
