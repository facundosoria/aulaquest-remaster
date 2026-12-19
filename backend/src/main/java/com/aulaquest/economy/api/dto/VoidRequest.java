package com.aulaquest.economy.api.dto;

import java.util.UUID;

/**
 * @param voidId lo pone quien pide: repetirlo devuelve la misma anulación
 * @param reason optativo, hasta 100 caracteres
 */
public record VoidRequest(UUID voidId, String reason) {
}
