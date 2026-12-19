package com.aulaquest.identity.api.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record VerifyCodeRequest(@NotNull UUID challengeId, @NotBlank String code) {
}
