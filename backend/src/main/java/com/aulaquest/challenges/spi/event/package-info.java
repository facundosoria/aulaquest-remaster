/**
 * Los eventos de {@code challenges}. Se publican dentro de la transacción y llegan a los oyentes
 * ({@code @TransactionalEventListener}) después del commit; si se deshace, no llegan. Todos llevan
 * {@code organizationId}, {@code cohortId}, {@code challengeId} y {@code occurredAt}.
 */
package com.aulaquest.challenges.spi.event;
