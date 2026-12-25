package com.aulaquest.identity.spi;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Las cuentas de la organización del hilo ({@code TenantScope}), para los módulos que necesitan
 * saber quién es alguien: si existe, su rol, su estado y su nombre. Una cuenta de otra organización
 * no aparece. Se pregunta en el momento y dentro de la transacción de quien llama.
 */
public interface AccountDirectory {

	/** Cuántos correos se pueden preguntar de una vez en {@link #activatedStudents}: la lista de una cohorte. */
	int MAX_EMAILS = 350;

	/** Cuántas cuentas trae como mucho {@link #activatedIds}. */
	int MAX_IDS = 500;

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

	/**
	 * De esos correos, cuáles son de un alumno de la organización del hilo que ya activó su cuenta (eligió su clave),
	 * aunque después lo hayan suspendido. No dice por qué los demás no están: sin cuenta, sin activar, de personal, dado
	 * de baja o de otra organización se ven igual. No distingue mayúsculas ni espacios alrededor.
	 *
	 * @return los que cumplen, escritos como llegaron
	 * @throws IllegalArgumentException con más de {@value #MAX_EMAILS}
	 * @throws IllegalStateException si el hilo no tiene organización
	 */
	Set<String> activatedStudents(Collection<String> emails);

	/**
	 * Las cuentas de la organización del hilo que ya eligieron su clave y pueden entrar (activas o esperando curso), de
	 * a tandas y en orden de id. Para recorrerlas todas se pide con el último id de la tanda anterior, hasta que venga
	 * vacía.
	 *
	 * @param after el último id que ya se vio, o {@code null} para empezar
	 * @throws IllegalArgumentException si {@code limit} no va de 1 a {@value #MAX_IDS}
	 * @throws IllegalStateException si el hilo no tiene organización
	 */
	List<UUID> activatedIds(UUID after, int limit);
}
