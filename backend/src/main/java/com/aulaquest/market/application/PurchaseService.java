package com.aulaquest.market.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.economy.spi.Charge;
import com.aulaquest.economy.spi.ChargeKind;
import com.aulaquest.economy.spi.CoinReceipt;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.ItemDelivery;
import com.aulaquest.economy.spi.LivesPurchase;
import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.Order;
import com.aulaquest.market.domain.port.Orders;
import com.aulaquest.market.domain.port.RowLocks;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;
import com.aulaquest.market.domain.rules.PurchaseRules;
import com.aulaquest.market.domain.rules.UnavailableReason;
import com.aulaquest.market.spi.event.PurchaseConfirmed;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La compra directa: una transacción que o deja la compra confirmada, con las monedas cobradas, el stock
 * tomado y el ítem entregado (o las vidas sumadas), o no deja nada. Reemplaza la saga del viejo, con sus
 * reservas y compensaciones ({@code mkt/services/impl/OrderHoldServiceImpl.java:173-274},
 * {@code mkt/services/impl/PurchaseRollbackServiceImpl.java:94-156}).
 *
 * <p>Orden fijo: la clave; la cohorte activa y el alumno que la cursa, preguntados a {@code courses}; la
 * oferta bloqueada; la cohorte para compartir ({@code confirmStudying}, ordenado contra un retiro o un
 * archivo en curso); la compra guardada (la clave choca acá, antes del cobro); la oferta activa, sin
 * vencer y con stock; el cobro en {@code economy}, que bloquea la cuenta; la entrega; la venta. El cobro va
 * antes de la entrega a propósito: un rechazo de la entrega deshace también el cobro.
 *
 * <p>No depende de ningún evento de {@code courses}: si un retiro o un archivo no llegó a cerrar la cuenta
 * de {@code economy}, la compra lo ve igual, porque pregunta en el momento.
 */
@Service
public class PurchaseService {

	private final Orders orders;
	private final RowLocks locks;
	private final MarketGuard guard;
	private final CohortMemberships memberships;
	private final EconomyLedger ledger;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final Clock clock;
	private final SellableItems sellable;

	public PurchaseService(Orders orders, RowLocks locks, MarketGuard guard, CohortMemberships memberships,
			EconomyLedger ledger, ApplicationEventPublisher events, PlatformTransactionManager transactions, Clock clock,
			SellableItems sellable) {
		this.sellable = sellable;
		this.orders = orders;
		this.locks = locks;
		this.guard = guard;
		this.memberships = memberships;
		this.ledger = ledger;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/**
	 * Compra una unidad de la oferta. La misma clave del mismo alumno devuelve la misma compra
	 * ({@code repeated}); con otra oferta, 409. Dos pedidos con la misma clave a la vez chocan contra el
	 * único de la clave: el segundo se deshace entero y responde con lo que dejó el primero.
	 */
	public PurchaseResult purchase(AuthenticatedUser user, UUID cohortId, UUID offerId, String rawKey) {
		String key = PurchaseRules.idempotencyKey(rawKey);
		if (offerId == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la oferta.");
		}
		try {
			return transaction.execute(status -> buy(user, cohortId, offerId, key));
		} catch (DataIntegrityViolationException sameKeyAtOnce) {
			if (!UniqueKeys.violated(sameKeyAtOnce, Order.IDEMPOTENCY_CONSTRAINT)) {
				throw sameKeyAtOnce;
			}
			return transaction.execute(status -> orders.findByStudentIdAndIdempotencyKey(user.accountId(), key)
					.map(previous -> replay(previous, cohortId, offerId)).orElseThrow(() -> sameKeyAtOnce));
		}
	}

	private PurchaseResult buy(AuthenticatedUser user, UUID cohortId, UUID offerId, String key) {
		UUID studentId = user.accountId();
		Optional<Order> previous = orders.findByStudentIdAndIdempotencyKey(studentId, key);
		if (previous.isPresent()) {
			return replay(previous.get(), cohortId, offerId);
		}
		MarketGuard.Guarded guarded = guard.of(cohortId, user);
		if (guarded.cohort().status() != CohortStatus.ACTIVE) {
			throw unavailable(UnavailableReason.COHORT_NOT_ACTIVE);
		}
		if (!guarded.access().canPurchase()) {
			throw MarketGuard.forbidden();
		}
		Offer offer = locks.lockOffer(offerId).filter(found -> found.isOf(cohortId)).orElseThrow(OfferService::notFound);
		if (!memberships.confirmStudying(cohortId, studentId)) {
			// Para saber por qué, una consulta que lee la base: la cohorte que cargó el guardia sigue en la
			// transacción con el estado de antes de esperar, y diría "activa" aunque se haya archivado.
			throw memberships.isValidatedStudent(cohortId, studentId) ? unavailable(UnavailableReason.COHORT_NOT_ACTIVE)
					: MarketGuard.forbidden();
		}
		// Una oferta publicada antes de que su tipo dejara de venderse: no se cobra ni se entrega.
		if (!sellable.sells(offer.itemType())) {
			throw unavailable(UnavailableReason.NO_EFFECT_YET);
		}
		// La hora y el stock, después de los bloqueos de la oferta y de la cohorte. La compra se guarda antes de
		// mirar el stock: un doble clic sobre la última unidad choca contra la clave (y repite la compra) en vez
		// de ver la oferta agotada por su propio primer pedido.
		Instant now = now();
		Order order = orders.saveAndFlush(new Order(studentId, offer, key, now));
		requireAvailable(offer, now);

		CoinReceipt charged = ledger.charge(new Charge(cohortId, studentId, BigDecimal.valueOf(offer.price()),
				ChargeKind.PURCHASE, order.id(), "Compra: " + offer.name()));
		UUID itemId = deliver(offer, order, cohortId, studentId);
		// Cobrar espera la cuenta de economy: la hora se vuelve a tomar después, y si la oferta venció mientras
		// tanto, no se vende y el cobro se deshace.
		Instant confirmedAt = now();
		requireAvailable(offer, confirmedAt);
		offer.sell();
		order.confirm(charged.entryId(), itemId, confirmedAt);
		orders.saveAndFlush(order);
		events.publishEvent(new PurchaseConfirmed(TenantScope.current().orElseThrow(), cohortId, studentId, order.id(),
				offer.id(), offer.itemType().name(), offer.price(), confirmedAt));
		return new PurchaseResult(OrderDetails.of(order), false);
	}

	/** El ítem al inventario, o las vidas a la cuenta ({@code life-cap-reached} si no entran). */
	private UUID deliver(Offer offer, Order order, UUID cohortId, UUID studentId) {
		Mechanics m = offer.mechanics();
		if (offer.itemType() == ItemType.LIFE) {
			ledger.creditPurchasedLives(new LivesPurchase(cohortId, studentId, m.livesGranted(), order.id()));
			return null;
		}
		return ledger.deliverItem(new ItemDelivery(cohortId, studentId, order.id(), offer.itemType().itemKind().orElseThrow(),
				offer.name(), m.uses(), m.durationMinutes(), m.multiplier(), m.challengeScope(), m.usableInExams(),
				m.consumptionRule())).itemId();
	}

	/** La misma clave otra vez: la misma oferta devuelve la compra que quedó; otra, 409. */
	private static PurchaseResult replay(Order previous, UUID cohortId, UUID offerId) {
		if (!previous.sameRequest(cohortId, offerId)) {
			throw new ProblemException(ProblemType.CONFLICT, "Esa clave de idempotencia ya se usó para otra compra.");
		}
		return new PurchaseResult(OrderDetails.of(previous), true);
	}

	private static void requireAvailable(Offer offer, Instant now) {
		Optional<UnavailableReason> reason = offer.unavailableReason(now);
		if (reason.isPresent()) {
			throw unavailable(reason.get());
		}
	}

	static ProblemException unavailable(UnavailableReason reason) {
		String detail = switch (reason) {
			case COHORT_NOT_ACTIVE -> "La cohorte no está activa.";
			case INACTIVE -> "La oferta está desactivada.";
			case EXPIRED -> "La oferta venció.";
			case SOLD_OUT -> "La oferta está agotada.";
			case NO_EFFECT_YET -> "Ese ítem todavía no tiene efecto: no se vende.";
		};
		return new ProblemException(ProblemType.OFFER_UNAVAILABLE, detail, Map.of("reason", reason.name()));
	}

	/** En microsegundos, como lo guarda PostgreSQL. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
