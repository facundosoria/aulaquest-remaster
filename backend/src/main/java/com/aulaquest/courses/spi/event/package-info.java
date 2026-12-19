/**
 * Los eventos de {@code courses}. Se publican dentro de la transacción y un oyente de otro módulo
 * los recibe después del commit, con {@code @TransactionalEventListener(phase = AFTER_COMMIT)}: si la
 * operación se deshace, el evento no llega. Todos llevan la organización, la cohorte y cuándo pasó.
 */
package com.aulaquest.courses.spi.event;
