package com.aulaquest.market.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.market.domain.MarketAccess;
import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.port.Offers;
import com.aulaquest.market.domain.port.Orders;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que lee el alumno: la tienda de su cohorte y sus compras. La tienda lista las ofertas activas y sin
 * vencer de un tipo que se vende, también las agotadas, cada una con si se puede comprar ahora y por qué no; en una cohorte que ya
 * no está activa, ninguna se puede comprar.
 */
@Service
public class StoreService {

	private final Offers offers;
	private final Orders orders;
	private final MarketGuard guard;
	private final TransactionTemplate readOnly;
	private final Clock clock;
	private final SellableItems sellable;

	public StoreService(Offers offers, Orders orders, MarketGuard guard, PlatformTransactionManager transactions,
			Clock clock, SellableItems sellable) {
		this.sellable = sellable;
		this.offers = offers;
		this.orders = orders;
		this.guard = guard;
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** La tienda de la cohorte, la oferta más nueva primero. */
	public Page<StoreOfferDetails> store(AuthenticatedUser user, UUID cohortId, int page, int size) {
		Pageable pageable = Pages.request(page, size, OfferService.NEWEST_FIRST);
		return readOnly.execute(status -> {
			boolean active = guard.require(cohortId, user, MarketAccess::canSeeStore).cohort().status() == CohortStatus.ACTIVE;
			Instant now = now();
			return offers.findStore(cohortId, sellable.types(), now, pageable).map(offer -> StoreOfferDetails.of(offer, active, now));
		});
	}

	/** Una oferta de la tienda; una desactivada, vencida o de un tipo que no se vende no está en la tienda: 404. */
	public StoreOfferDetails storeOffer(AuthenticatedUser user, UUID cohortId, UUID offerId) {
		return readOnly.execute(status -> {
			boolean active = guard.require(cohortId, user, MarketAccess::canSeeStore).cohort().status() == CohortStatus.ACTIVE;
			Instant now = now();
			Offer offer = offers.findByIdAndCohortId(offerId, cohortId)
					.filter(found -> found.active() && sellable.sells(found.itemType())
							&& (found.expiresAt() == null || found.expiresAt().isAfter(now)))
					.orElseThrow(OfferService::notFound);
			return StoreOfferDetails.of(offer, active, now);
		});
	}

	/** Las compras del alumno, la más nueva primero; {@code cohortId} filtra si viene. */
	public Page<OrderDetails> myOrders(AuthenticatedUser user, UUID cohortId, int page, int size) {
		requireOwnOrders(user);
		Pageable pageable = Pages.request(page, size, OfferService.NEWEST_FIRST);
		return readOnly.execute(status -> (cohortId == null ? orders.findByStudentId(user.accountId(), pageable)
				: orders.findByStudentIdAndCohortId(user.accountId(), cohortId, pageable)).map(OrderDetails::of));
	}

	/** Una compra suya; la de otro alumno no existe para él. */
	public OrderDetails myOrder(AuthenticatedUser user, UUID orderId) {
		requireOwnOrders(user);
		return readOnly.execute(status -> orders.findByIdAndStudentId(orderId, user.accountId()).map(OrderDetails::of)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa compra.")));
	}

	private static void requireOwnOrders(AuthenticatedUser user) {
		if (!MarketAccess.canSeeOwnOrders(user.permissions())) {
			throw MarketGuard.forbidden();
		}
	}

	/** En microsegundos, como lo guarda PostgreSQL. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
