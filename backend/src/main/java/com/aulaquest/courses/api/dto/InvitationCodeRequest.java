package com.aulaquest.courses.api.dto;

/** @param code de 1 a 20 letras sin tilde, dígitos, {@code -} o {@code _}; se guarda en mayúsculas */
public record InvitationCodeRequest(String code) {
}
