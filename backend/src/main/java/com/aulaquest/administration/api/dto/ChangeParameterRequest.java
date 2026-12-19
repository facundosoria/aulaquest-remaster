package com.aulaquest.administration.api.dto;

/**
 * @param value el valor nuevo, en el JSON que corresponde al parámetro
 * @param reason opcional, hasta 500 caracteres
 */
public record ChangeParameterRequest(Object value, String reason) {
}
