package com.aulaquest.economy.application;

/** La anulación de un ajuste. @param repeated el mismo pedido ya se había hecho */
public record VoidResult(CoinMovement movement, boolean repeated) {
}
