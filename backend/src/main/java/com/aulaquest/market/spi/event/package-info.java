/**
 * Los eventos de {@code market}. Se publican dentro de la transacción de la compra y un oyente de otro
 * módulo los recibe después del commit, con {@code @TransactionalEventListener(phase = AFTER_COMMIT)}: si
 * la compra se deshace, el evento no llega. Hoy uno: {@code PurchaseConfirmed}, una vez por compra
 * confirmada (una compra repetida con la misma clave no lo vuelve a publicar).
 */
package com.aulaquest.market.spi.event;
