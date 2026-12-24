package com.aulaquest.courses.api.dto;

/**
 * @param title obligatorio, hasta 200
 * @param description opcional, hasta 2.000
 * @param url http o https, hasta 2.048
 * @param version solo al editar: la que se leyó
 */
public record LinkRequest(String title, String description, String url, Integer version) {
}
