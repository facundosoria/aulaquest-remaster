package com.aulaquest.roadmap.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.roadmap.domain.Roadmap;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la base después de
 * tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia que ya estaba cargada en la transacción,
 * con lo que tenía antes de esperar ({@code PLAN.md} §11 n.º 121).
 *
 * <p>Toda escritura de la estructura de un camino (crear, editar o borrar una sección o un nodo) toma primero el
 * camino, y recién después lee sus secciones y sus nodos y revisa topes, referencias y ciclos. Así dos ediciones que
 * juntas cerrarían un ciclo se esperan y la segunda ve la primera (como el viejo,
 * {@code services/roadmap/src/main/java/com/utn/tpi/roadmap/repositories/RoadmapRepository.java:108} y {@code :118}).
 * Lo que se le pregunta a {@code courses} y a {@code challenges} se pregunta después, y la hora se toma al final.
 */
public interface RowLocks {

	/** El camino de la cohorte, de la organización del hilo, bloqueado y releído; vacío si la cohorte no tiene. */
	Optional<Roadmap> lockRoadmapOf(UUID cohortId);
}
