/**
 * Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities.
 *
 * <ul>
 *   <li>{@link com.aulaquest.grading.spi.GradingQueue#submit}: encola en la transacción de quien llama
 *       ({@code MANDATORY}); lanza {@code IllegalArgumentException} con un pedido que no cumple los topes, y
 *       {@code ProblemException} 409 o 429 con la clave repetida con otros datos o sin cupo.</li>
 *   <li>{@link com.aulaquest.grading.spi.GradingJobs}: consulta los trabajos de la organización del hilo; no lanza
 *       por un trabajo ajeno: es vacío.</li>
 *   <li>{@link com.aulaquest.grading.spi.GradingSources}: lo implementa quien encola; se llama sin transacción.</li>
 *   <li>{@link com.aulaquest.grading.spi.event.GradingFinished}: después del commit.</li>
 * </ul>
 */
package com.aulaquest.grading.spi;
