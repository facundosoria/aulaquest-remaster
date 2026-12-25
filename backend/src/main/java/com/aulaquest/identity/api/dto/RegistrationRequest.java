package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrationRequest(@NotBlank @Size(max = 100) String organization,
		@NotBlank @Size(max = 100) String invitationCode, @NotBlank @Size(max = 255) String email) {
}
