package com.aulaquest.market.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.market.domain.rules.ItemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Una compra confirmada de una unidad de una oferta. Guarda el precio y el nombre de la oferta al
 * comprar, aunque la oferta cambie después ({@code services/market/src/main/resources/db/migration/V1__baseline.sql:91}).
 * Una compra que no pasa no deja fila: no hay otro estado que {@code CONFIRMED}.
 *
 * <p>Se guarda al principio de la compra, para que la clave de idempotencia choque antes del cobro, y
 * se completa con {@link #confirm} en la misma transacción.
 */
@Entity(name = "MarketOrder")
@Table(name = "market_order")
public class Order {

	public static final String CONFIRMED = "CONFIRMED";
	/** El único de la clave de idempotencia, por nombre: la compra lo atrapa a él y a nada más. */
	public static final String IDEMPOTENCY_CONSTRAINT = "market_order_idempotency_key";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Column(name = "offer_id", nullable = false, updatable = false)
	private UUID offerId;

	@Column(name = "idempotency_key", nullable = false, updatable = false, length = 100)
	private String idempotencyKey;

	@Column(name = "offer_name", nullable = false, updatable = false, length = 50)
	private String offerName;

	@Enumerated(EnumType.STRING)
	@Column(name = "item_type", nullable = false, updatable = false, length = 20)
	private ItemType itemType;

	@Column(nullable = false, updatable = false)
	private int quantity;

	@Column(nullable = false, updatable = false)
	private int price;

	@Column(nullable = false, length = 20)
	private String status;

	@Column(name = "coin_entry_id")
	private UUID coinEntryId;

	@Column(name = "item_id")
	private UUID itemId;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected Order() {
	}

	/** La compra de una unidad de la oferta, al precio y con el nombre que tiene ahora. */
	public Order(UUID studentId, Offer offer, String idempotencyKey, Instant now) {
		this.cohortId = offer.cohortId();
		this.studentId = Objects.requireNonNull(studentId);
		this.offerId = Objects.requireNonNull(offer.id());
		this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
		this.offerName = offer.name();
		this.itemType = offer.itemType();
		this.quantity = 1;
		this.price = offer.price();
		this.status = CONFIRMED;
		this.createdAt = Objects.requireNonNull(now);
	}

	/**
	 * Deja el cobro y lo entregado. La hora es la de después del último bloqueo de la compra.
	 *
	 * @param itemId el ítem del inventario; {@code null} solo en una compra de vidas
	 */
	public void confirm(UUID coinEntry, UUID item, Instant confirmedAt) {
		if ((item == null) != (itemType == ItemType.LIFE)) {
			throw new IllegalArgumentException("Una compra de vidas no tiene ítem, y las demás sí");
		}
		this.coinEntryId = Objects.requireNonNull(coinEntry, "Falta el asiento del cobro");
		this.itemId = item;
		this.createdAt = Objects.requireNonNull(confirmedAt);
	}

	/** Si un pedido con la misma clave es el mismo: la misma oferta de la misma cohorte. */
	public boolean sameRequest(UUID cohort, UUID offer) {
		return cohortId.equals(cohort) && offerId.equals(offer);
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID studentId() {
		return studentId;
	}

	public UUID offerId() {
		return offerId;
	}

	public String idempotencyKey() {
		return idempotencyKey;
	}

	public String offerName() {
		return offerName;
	}

	public ItemType itemType() {
		return itemType;
	}

	public int quantity() {
		return quantity;
	}

	public int price() {
		return price;
	}

	public String status() {
		return status;
	}

	public UUID coinEntryId() {
		return coinEntryId;
	}

	public UUID itemId() {
		return itemId;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
