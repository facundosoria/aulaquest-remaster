/**
 * Los eventos de {@code economy}. Se publican dentro de la transacción del movimiento y un oyente de
 * otro módulo los recibe después del commit, con {@code @TransactionalEventListener(phase = AFTER_COMMIT)}:
 * si el movimiento se deshace, el evento no llega. Uno por asiento ({@code CoinsMoved},
 * {@code LivesMoved}), y {@code LivesExhausted} cuando un asiento deja las vidas en 0. Todos llevan la
 * organización, la cohorte, el alumno y cuándo pasó.
 */
package com.aulaquest.economy.spi.event;
