package com.aulaquest.identity.api.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record ResendCodeRequest(@NotNull UUID challengeId) {
}
