package com.aulaquest.theoretical.api.dto;

import java.util.UUID;

import com.aulaquest.challenges.spi.AttemptStatus;

/** @param outcome {@code GRADED}, o {@code CANCELLED} si el alumno ya no cursa */
public record GradingResponse(UUID attemptId, AttemptStatus outcome) {
}
