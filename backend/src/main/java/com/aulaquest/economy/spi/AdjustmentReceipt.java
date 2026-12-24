package com.aulaquest.economy.spi;

import java.math.BigDecimal;

/**
 * @param coinsMoved lo que se movió, con signo; 0 si no hizo falta o no había de dónde
 * @param coinsKept lo que el intento sigue teniendo pagado: si quedó desaprobado, es lo no recuperado
 * @param livesMoved las vidas sumadas o restadas
 * @param repeated la revisión ya estaba hecha: no se movió nada, y los montos son los de la primera vez
 */
public record AdjustmentReceipt(BigDecimal coinsMoved, BigDecimal coinsKept, int livesMoved, boolean repeated) {
}
