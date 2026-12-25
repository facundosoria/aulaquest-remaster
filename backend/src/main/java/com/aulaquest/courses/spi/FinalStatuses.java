package com.aulaquest.courses.spi;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * La condición cargada de los alumnos que cursan una cohorte. Solo lee. Sin organización en el hilo lanza
 * {@link IllegalStateException}.
 */
public interface FinalStatuses {

	/**
	 * Solo trae a los alumnos validados y sin retirar que ya la tienen cargada. Con la colección vacía no consulta la
	 * base; una cohorte de otra organización da el mapa vacío.
	 */
	Map<UUID, StudentFinalStatus> of(UUID cohortId, Collection<UUID> studentIds);
}
