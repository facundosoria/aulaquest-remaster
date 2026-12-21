package com.aulaquest.administration.domain.port;

import java.util.Optional;

import com.aulaquest.administration.domain.ParameterValue;
import com.aulaquest.administration.domain.SettingValue;

/**
 * Los valores de la organización del hilo bloqueados ({@code SELECT … FOR UPDATE}) hasta el final de la
 * transacción y <b>leídos de la base después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve
 * la instancia que ya estaba cargada en la transacción, con lo que tenía antes de esperar ({@code PLAN.md} §11
 * n.º 121). Dos cambios del mismo valor se hacen uno después del otro y sus versiones salen seguidas.
 *
 * <p>La hora del cambio se toma después de esto: la versión N+1 no queda con una hora anterior a la N
 * ({@code AGENTS.md}, "Cómo se trabaja" n.º 10).
 */
public interface RowLocks {

	Optional<ParameterValue> lockParameter(String key);

	Optional<SettingValue> lockSetting(String key);
}
