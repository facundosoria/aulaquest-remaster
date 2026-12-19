package com.aulaquest.identity.spi;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Las cuentas de la organización del hilo ({@code TenantScope}), para los módulos que necesitan
 * saber quién es alguien: si existe, su rol, su estado y su nombre. Una cuenta de otra organización
 * no aparece. Se pregunta en el momento y dentro de la transacción de quien llama.
 */
public interface AccountDirectory {

	/**
	 * @return la cuenta, o vacío si no existe en la organización del hilo
	 * @throws IllegalStateException si el hilo no tiene organización: nunca devuelve la de otra
	 */
	Optional<AccountSummary> find(UUID accountId);

	/**
	 * @return las que existen en la organización del hilo, en cualquier orden; las demás se omiten
	 * @throws IllegalStateException si el hilo no tiene organización
	 */
	List<AccountSummary> findAll(Collection<UUID> accountIds);
}
