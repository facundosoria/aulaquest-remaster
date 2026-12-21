/**
 * Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities.
 *
 * <ul>
 *   <li>{@link com.aulaquest.roadmap.spi.StudentProgress}: la XP y el nivel de un alumno, calculados al leer.</li>
 *   <li>{@link com.aulaquest.roadmap.spi.XpCredits}: acreditar XP desde otro módulo, en su transacción
 *       ({@code MANDATORY}) e idempotente por referencia; quien llama tiene bloqueada su referencia.</li>
 *   <li>{@link com.aulaquest.roadmap.spi.XpSource}: la lista de lo permitido de quién acredita.</li>
 * </ul>
 *
 * <p>Al revés, {@code roadmap} implementa {@code challenges.spi.AttemptOpeningCondition}: un desafío que está en el
 * camino se abre solo si el camino lo deja.
 */
package com.aulaquest.roadmap.spi;
