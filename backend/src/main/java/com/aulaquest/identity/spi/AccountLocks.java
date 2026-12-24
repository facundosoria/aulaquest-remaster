package com.aulaquest.identity.spi;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Para quien escribe algo que depende del rol o del estado de una cuenta: las toma y las lee de una vez, así un
 * cambio de rol a la vez espera, o se lo ve.
 */
public interface AccountLocks {

	/**
	 * Toma las cuentas hasta el final de la transacción de quien llama, en orden de id, y las devuelve como quedaron.
	 * Las que no existen en la organización del hilo se omiten.
	 *
	 * @throws org.springframework.transaction.IllegalTransactionStateException sin transacción abierta
	 */
	List<AccountSummary> lockAll(Collection<UUID> accountIds);
}
