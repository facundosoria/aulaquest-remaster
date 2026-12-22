package com.aulaquest.ai.domain.port;

import java.util.Optional;

import com.aulaquest.ai.domain.AiOrgSettings;

/** Los ajustes de la organización del hilo: una fila o ninguna. */
public interface OrgSettings {

	Optional<AiOrgSettings> findFirstBy();

	/** La misma fila, bloqueada hasta el final de la transacción, para cambiarla. */
	Optional<AiOrgSettings> findForUpdateBy();

	AiOrgSettings saveAndFlush(AiOrgSettings settings);
}
