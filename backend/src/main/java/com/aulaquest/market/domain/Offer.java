package com.aulaquest.market.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;
import com.aulaquest.market.domain.rules.OfferRules;
import com.aulaquest.market.domain.rules.StockRules;
import com.aulaquest.market.domain.rules.UnavailableReason;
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
 * Una oferta de la tienda de una cohorte. Sale de una plantilla: copia su tipo y su mecánica, que el
 * docente puede cambiar; el tipo y la plantilla no cambian después. Se activa y se desactiva; no se
 * borra. Los valores llegan revisados por {@link OfferRules}; la oferta cuida su stock: no vende sin
 * unidades y lo disponible es siempre el total menos lo vendido.
 */
@Entity(name = "MarketOffer")
@Table(name = "market_offer")
public class Offer {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "template_key", nullable = false, updatable = false, length = 50)
	private String templateKey;

	@Enumerated(EnumType.STRING)
	@Column(name = "item_type", nullable = false, updatable = false, length = 20)
	private ItemType itemType;

	@Column(nullable = false, length = OfferRules.MAX_NAME)
	private String name;

	@Column(length = OfferRules.MAX_DESCRIPTION)
	private String description;

	@Column(nullable = false)
	private int price;

	@Column(name = "total_stock")
	private Integer totalStock;

	@Column(name = "available_stock")
	private Integer availableStock;

	@Column(name = "units_sold", nullable = false)
	private int unitsSold;

	@Column(nullable = false)
	private boolean active;

	@Column(name = "expires_at")
	private Instant expiresAt;

	private Integer uses;

	@Column(name = "duration_minutes")
	private Integer durationMinutes;

	@Column(precision = 4, scale = 2)
	private BigDecimal multiplier;

	@Enumerated(EnumType.STRING)
	@Column(name = "challenge_scope", length = 20)
	private ChallengeScope challengeScope;

	@Column(name = "usable_in_exams")
	private Boolean usableInExams;

	@Enumerated(EnumType.STRING)
	@Column(name = "consumption_rule", length = 30)
	private ConsumptionRule consumptionRule;

	@Column(name = "lives_granted")
	private Integer livesGranted;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	protected Offer() {
	}

	/**
	 * Una oferta nueva, sin vender nada: lo disponible es el total.
	 *
	 * @param totalStock {@code null} es sin límite
	 * @param expiresAt {@code null} es sin vencimiento
	 */
	public Offer(UUID cohortId, String templateKey, ItemType itemType, String name, String description, int price,
			Integer totalStock, Instant expiresAt, boolean active, Mechanics mechanics, Instant now, UUID actor) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.templateKey = Objects.requireNonNull(templateKey);
		this.itemType = Objects.requireNonNull(itemType);
		this.name = Objects.requireNonNull(name);
		this.description = description;
		this.price = price;
		this.totalStock = totalStock;
		this.availableStock = totalStock;
		this.unitsSold = 0;
		this.expiresAt = expiresAt;
		this.active = active;
		apply(mechanics);
		this.createdAt = Objects.requireNonNull(now);
		this.createdBy = Objects.requireNonNull(actor);
		this.updatedAt = now;
		this.updatedBy = actor;
	}

	/**
	 * Deja la oferta con estos valores, ya revisados. Si el total cambia, lo disponible es el nuevo total
	 * menos lo vendido; un total por debajo de lo vendido es 400. No se vuelve a "sin límite".
	 *
	 * @throws IllegalArgumentException si pide volver a "sin límite": la edición no lo admite
	 */
	public void update(String newName, String newDescription, int newPrice, Integer newTotalStock, Instant newExpiresAt,
			boolean newActive, Mechanics mechanics, Instant now, UUID actor) {
		if (!Objects.equals(newTotalStock, totalStock)) {
			if (newTotalStock == null) {
				throw new IllegalArgumentException("Una oferta con stock no vuelve a sin límite");
			}
			this.availableStock = StockRules.availableAfterEdit(newTotalStock, unitsSold);
			this.totalStock = newTotalStock;
		}
		this.name = Objects.requireNonNull(newName);
		this.description = newDescription;
		this.price = newPrice;
		this.expiresAt = newExpiresAt;
		this.active = newActive;
		apply(mechanics);
		this.updatedAt = Objects.requireNonNull(now);
		this.updatedBy = Objects.requireNonNull(actor);
	}

	/** Por qué no se puede comprar ahora (desactivada, vencida, agotada), o vacío si se puede. */
	public Optional<UnavailableReason> unavailableReason(Instant now) {
		return OfferRules.unavailable(active, expiresAt, availableStock, now);
	}

	/**
	 * Vende una unidad: baja lo disponible (si tiene límite) y suma una venta. Se llama con la oferta
	 * bloqueada y después de revisar {@link #unavailableReason}.
	 *
	 * @throws IllegalStateException si está agotada
	 */
	public void sell() {
		this.availableStock = StockRules.takeOne(availableStock);
		this.unitsSold++;
	}

	public boolean isOf(UUID cohort) {
		return cohortId.equals(cohort);
	}

	public Mechanics mechanics() {
		return new Mechanics(uses, durationMinutes, multiplier, challengeScope, usableInExams, consumptionRule,
				livesGranted);
	}

	private void apply(Mechanics mechanics) {
		Objects.requireNonNull(mechanics);
		this.uses = mechanics.uses();
		this.durationMinutes = mechanics.durationMinutes();
		this.multiplier = mechanics.multiplier();
		this.challengeScope = mechanics.challengeScope();
		this.usableInExams = mechanics.usableInExams();
		this.consumptionRule = mechanics.consumptionRule();
		this.livesGranted = mechanics.livesGranted();
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public String templateKey() {
		return templateKey;
	}

	public ItemType itemType() {
		return itemType;
	}

	public String name() {
		return name;
	}

	public String description() {
		return description;
	}

	public int price() {
		return price;
	}

	public Integer totalStock() {
		return totalStock;
	}

	public Integer availableStock() {
		return availableStock;
	}

	public int unitsSold() {
		return unitsSold;
	}

	public boolean active() {
		return active;
	}

	public Instant expiresAt() {
		return expiresAt;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
