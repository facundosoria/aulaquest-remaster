package com.aulaquest.market.application;

/** @param repeated la misma clave ya había comprado esto: es la misma compra y no se movió nada */
public record PurchaseResult(OrderDetails order, boolean repeated) {
}
