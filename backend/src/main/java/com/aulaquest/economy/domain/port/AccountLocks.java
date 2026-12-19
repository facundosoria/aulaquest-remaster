package com.aulaquest.economy.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.Account;

/**
 * La cuenta bloqueada ({@code SELECT … FOR UPDATE}) hasta el final de la transacción, leída de la base
 * después de tener el bloqueo. Todo lo que cambia una cuenta pasa por acá: dos movimientos a la vez se
 * esperan y el segundo ve lo que dejó el primero, <b>aunque la cuenta ya estuviera cargada</b> en la
 * transacción (una consulta con bloqueo de JPA devuelve la instancia que ya tiene, sin releerla).
 */
public interface AccountLocks {

	Optional<Account> lock(UUID accountId);

	Optional<Account> lock(UUID cohortId, UUID studentId);
}
