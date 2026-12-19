package com.aulaquest.challenges.application;

/** @param created {@code true} si se abrió ahora (201); {@code false} si ya estaba abierto (200) */
public record OpenedAttempt(AttemptDetails attempt, boolean created) {
}
