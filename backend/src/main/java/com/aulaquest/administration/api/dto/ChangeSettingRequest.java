package com.aulaquest.administration.api.dto;

/** @param value el valor nuevo; {@code null} borra el logo o el favicon */
public record ChangeSettingRequest(Object value) {
}
