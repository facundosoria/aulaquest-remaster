package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/** @param repeated la referencia ya se había cobrado: es el mismo asiento y no se movió nada */
public record CoinReceipt(UUID entryId, BigDecimal balanceAfter, boolean repeated) {
}
