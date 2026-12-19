package com.aulaquest.economy.spi;

import java.util.UUID;

/** @param repeated la referencia ya se había acreditado: es el mismo asiento y no se movió nada */
public record LivesReceipt(UUID entryId, int livesAfter, boolean repeated) {
}
