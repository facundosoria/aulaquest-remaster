package com.aulaquest.identity.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AttemptCounter;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.LoginChallenge;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.RefreshToken;
import com.aulaquest.identity.domain.Session;

/**
 * Las filas de {@code identity} bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y
 * <b>leídas de la base después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia
 * que ya estaba cargada en la transacción, con lo que tenía antes de esperar ({@code PLAN.md} §11 n.º 121).
 *
 * <p>Quien decide con la hora la toma después de esto, no antes: si esperó la fila mientras vencía algo, decide
 * con la hora de después ({@code AGENTS.md}, "Cómo se trabaja" n.º 10).
 *
 * <p>Orden de los bloqueos al renovar: la sesión y después su token de renovación, el mismo orden en que la
 * purga borra la sesión y, en cascada, sus tokens.
 *
 * <p>Orden al activar una cuenta: la cuenta y después su enlace. El comando del primer administrador bloquea antes la
 * organización y después sus cuentas.
 *
 * <p>Al inscribir, aprobar y deshacer un retiro, {@code courses} escribe primero la suya y la cuenta se bloquea al
 * final. Al asignar un docente es al revés: toma la cuenta y después escribe la cohorte. No se cruzan porque quien
 * tiene la cohorte pide la cuenta de un alumno, y la asignación rechaza a los alumnos antes de escribir.
 */
public interface RowLocks {

	/** Dos intentos a la vez se cuentan los dos. */
	Optional<AttemptCounter> lockCounter(UUID organizationId, AttemptLimit bucket, String keyHash);

	/** Dos altas del primer administrador a la vez se deciden de a una. */
	Optional<Organization> lockOrganization(UUID id);

	/** La cuenta, de la organización del hilo: activar, reenviar y anular a la vez se deciden de a uno. */
	Optional<Account> lockAccount(UUID id);

	/** El mismo enlace abierto dos veces a la vez se usa una sola. */
	Optional<OneTimeToken> lockOneTimeToken(String tokenHash);

	/** Dos códigos probados a la vez cuentan como dos intentos. */
	Optional<LoginChallenge> lockLoginChallenge(UUID id);

	Optional<Session> lockSession(UUID id);

	/** Las sesiones abiertas de la cuenta, en orden de id: para cerrarlas todas con la hora de después. */
	List<Session> lockOpenSessionsOf(UUID accountId);

	/** Dos renovaciones a la vez con el mismo token: la segunda ve el uso de la primera. */
	Optional<RefreshToken> lockRefreshToken(UUID id);
}
