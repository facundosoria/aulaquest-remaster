package com.aulaquest.theoretical.api.dto;

import java.time.Instant;

public record AnswerResponse(int position, Instant savedAt) {
}
