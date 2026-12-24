package com.aulaquest.market.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.market.domain.MarketAccess;
import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.Template;
import com.aulaquest.market.domain.port.Offers;
import com.aulaquest.market.domain.port.RowLocks;
import com.aulaquest.market.domain.port.Templates;
import com.aulaquest.market.domain.rules.Mechanics;
import com.aulaquest.market.domain.rules.OfferRules;
import com.aulaquest.market.domain.rules.UnavailableReason;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Las plantillas y las ofertas de la tienda de una cohorte, para quien la maneja. Publicar y editar
 * piden la cohorte activa, preguntada a {@code courses} en el momento, como el viejo
 * ({@code mkt/services/impl/CourseCatalogManageServiceImpl.java:319}, {@code :416}). Editar bloquea la
 * oferta y decide con el stock y la hora de después del bloqueo.
 */
@Service
public class OfferService {

	/** La más nueva primero; el id desempata. */
	static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

	private final Templates templates;
	private final Offers offers;
	private final RowLocks locks;
	private final MarketGuard guard;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;
	private final SellableItems sellable;

	public OfferService(Templates templates, Offers offers, RowLocks locks, MarketGuard guard,
			PlatformTransactionManager transactions, Clock clock, SellableItems sellable) {
		this.sellable = sellable;
		this.templates = templates;
		this.offers = offers;
		this.locks = locks;
		this.guard = guard;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** Las cuatro plantillas, por clave. */
	public List<TemplateDetails> templates(AuthenticatedUser user) {
		if (!MarketAccess.canSeeTemplates(user.permissions())) {
			throw MarketGuard.forbidden();
		}
		return readOnly.execute(status -> templates.findAllByOrderByTemplateKeyAsc().stream()
				.map(template -> TemplateDetails.of(template, sellable.sells(template.itemType()))).toList());
	}

	/** Las ofertas de la cohorte, la más nueva primero; {@code active} filtra si viene. */
	public Page<OfferDetails> list(AuthenticatedUser user, UUID cohortId, Boolean active, int page, int size) {
		Pageable pageable = Pages.request(page, size, NEWEST_FIRST);
		return readOnly.execute(status -> {
			guard.require(cohortId, user, MarketAccess::canSeeOffers);
			Page<Offer> found = active == null ? offers.findByCohortId(cohortId, pageable)
					: offers.findByCohortIdAndActive(cohortId, active, pageable);
			return found.map(this::details);
		});
	}

	public OfferDetails get(AuthenticatedUser user, UUID cohortId, UUID offerId) {
		return readOnly.execute(status -> {
			guard.require(cohortId, user, MarketAccess::canSeeOffers);
			return details(offers.findByIdAndCohortId(offerId, cohortId).orElseThrow(OfferService::notFound));
		});
	}

	/** Publica una oferta desde una plantilla: copia su tipo y lo que el pedido no dice. */
	public OfferDetails create(AuthenticatedUser user, UUID cohortId, OfferInput input) {
		return transaction.execute(status -> {
			MarketGuard.Guarded guarded = guard.require(cohortId, user, MarketAccess::canWriteOffers);
			requireActive(guarded);
			String name = OfferRules.name(input.name());
			String description = OfferRules.description(input.description());
			int price = OfferRules.price(input.price());
			Integer totalStock = OfferRules.totalStock(input.totalStock());
			Template template = input.templateKey() == null ? null
					: templates.findByTemplateKey(input.templateKey()).orElse(null);
			if (template == null) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR, "No existe esa plantilla.");
			}
			sellable.requireForOffer(template.itemType());
			Mechanics mechanics = OfferRules.mechanics(template.itemType(), template.defaults(), input.mechanics());
			Instant now = now();
			Instant expiresAt = OfferRules.expiresAt(input.expiresAt(), now);
			boolean active = input.active() == null || input.active();
			return details(offers.saveAndFlush(new Offer(cohortId, template.key(), template.itemType(), name,
					description, price, totalStock, expiresAt, active, mechanics, now, user.accountId())));
		});
	}

	/**
	 * Edita una oferta de la cohorte: lo que no viene queda como estaba. Bloquea la oferta, y el total
	 * contra lo vendido y el vencimiento se revisan con lo que hay después del bloqueo: si esperó una
	 * compra, cuenta esa venta; si esperó mientras pasaba la hora, el vencimiento ya no es futuro.
	 */
	public OfferDetails update(AuthenticatedUser user, UUID cohortId, UUID offerId, OfferInput input) {
		return transaction.execute(status -> {
			MarketGuard.Guarded guarded = guard.require(cohortId, user, MarketAccess::canWriteOffers);
			requireActive(guarded);
			if (input.templateKey() != null) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR, "La plantilla de una oferta no cambia.");
			}
			Offer offer = locks.lockOffer(offerId).filter(found -> found.isOf(cohortId)).orElseThrow(OfferService::notFound);
			// La hora, después del bloqueo.
			Instant now = now();
			String name = input.name() == null ? offer.name() : OfferRules.name(input.name());
			String description = input.description() == null ? offer.description()
					: OfferRules.description(input.description());
			int price = input.price() == null ? offer.price() : OfferRules.price(input.price());
			Integer totalStock = input.totalStock() == null ? offer.totalStock() : OfferRules.totalStock(input.totalStock());
			Instant expiresAt = input.expiresAt() == null ? offer.expiresAt() : OfferRules.expiresAt(input.expiresAt(), now);
			boolean active = input.active() == null ? offer.active() : input.active();
			// De un tipo que no se vende, lo único que se admite es dejarla desactivada.
			if (active) {
				sellable.requireForOffer(offer.itemType());
			}
			Mechanics mechanics = OfferRules.mechanics(offer.itemType(), offer.mechanics(), input.mechanics());
			offer.update(name, description, price, totalStock, expiresAt, active, mechanics, now, user.accountId());
			return details(offers.saveAndFlush(offer));
		});
	}

	private OfferDetails details(Offer offer) {
		return OfferDetails.of(offer, sellable.sells(offer.itemType()));
	}

	/** La tienda no se cambia en una cohorte en borrador o archivada. */
	private static void requireActive(MarketGuard.Guarded guarded) {
		if (guarded.cohort().status() != CohortStatus.ACTIVE) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte no está activa: su tienda no se cambia.",
					Map.of("reason", UnavailableReason.COHORT_NOT_ACTIVE.name()));
		}
	}

	/** En microsegundos, como lo guarda PostgreSQL. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa oferta en la cohorte.");
	}
}
