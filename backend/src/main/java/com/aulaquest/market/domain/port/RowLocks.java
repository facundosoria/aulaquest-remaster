package com.aulaquest.market.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.market.domain.Offer;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la
 * base después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia que ya
 * estaba cargada en la transacción, con lo que tenía antes de esperar ({@code economy}, {@code PLAN.md}
 * §11 n.º 121).
 *
 * <p>Orden de los bloqueos en todo {@code market}: la oferta, la cohorte de {@code courses} para
 * compartir ({@code CohortMemberships.confirmStudying}) y al final la cuenta de {@code economy}. Nadie
 * que tenga la cohorte o la cuenta espera una oferta.
 */
public interface RowLocks {

	/** La oferta de la organización del hilo, para venderla o editarla. */
	Optional<Offer> lockOffer(UUID offerId);
}
