package com.aulaquest.notifications.application;

import java.util.function.Supplier;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que un oyente le pregunta a los {@code spi} de otros módulos, en una transacción de solo lectura propia
 * ({@code REQUIRES_NEW}): un oyente posterior al commit todavía tiene atada al hilo la transacción de quien
 * publicó el evento, con su sesión y las entities que cargó; leer ahí daría lo que ya estaba en memoria y no lo
 * que hay en la base.
 */
@Component
class FreshReads {

	private final TransactionTemplate transaction;

	FreshReads(PlatformTransactionManager transactions) {
		this.transaction = new TransactionTemplate(transactions);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.transaction.setReadOnly(true);
	}

	<T> T read(Supplier<T> work) {
		return transaction.execute(status -> work.get());
	}
}
