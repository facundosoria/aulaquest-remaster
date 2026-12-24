package com.aulaquest.courses.api.dto;

/**
 * @param title obligatorio, hasta 200
 * @param description opcional, hasta 2.000
 * @param visible solo al editar: una sección nace oculta
 * @param version solo al editar: la que se leyó
 */
public record SectionRequest(String title, String description, Boolean visible, Integer version) {
}
