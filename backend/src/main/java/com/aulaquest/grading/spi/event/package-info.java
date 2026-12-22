/**
 * Eventos de {@code grading}. Se publican dentro de la transacción y llegan a quien los escucha con
 * {@code @TransactionalEventListener} después del commit; si se deshace, no llegan. Si el oyente falla o la
 * aplicación se cae entre el commit y el oyente, el evento se pierde pero el resultado no: quien encoló lo encuentra
 * con {@link com.aulaquest.grading.spi.GradingJobs#findByKey}. El oyente tiene que ser idempotente.
 */
package com.aulaquest.grading.spi.event;
