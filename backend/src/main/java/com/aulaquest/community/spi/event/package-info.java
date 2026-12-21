/**
 * Los eventos de {@code community}. Se publican dentro de la transacción y llegan a los oyentes
 * ({@code @TransactionalEventListener}) después del commit; si se deshace, no llegan. Todos llevan
 * {@code organizationId}, {@code cohortId}, {@code postId}, {@code postTitle} (hasta 255, para que quien escucha no
 * tenga que preguntar por la publicación) y {@code occurredAt}. Ningún módulo necesita estos eventos para decidir
 * nada: {@code community} le pregunta a {@code courses.spi} en cada pedido y no escucha ninguno.
 */
package com.aulaquest.community.spi.event;
