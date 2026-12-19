package com.aulaquest.identity.api.dto;

import java.time.Instant;

public record RefreshResponse(Instant accessExpiresAt) {
}
