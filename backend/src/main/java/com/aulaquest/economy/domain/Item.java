package com.aulaquest.economy.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.economy.spi.ItemKind;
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
 * Un ítem que el alumno compró. Copia del ofrecimiento lo que hace falta para usarlo después, como el
 * viejo ({@code acc/entity/inventory/InventoryItemEntity.java:87-191}): o tiene usos o tiene duración,
 * nunca las dos cosas ni ninguna.
 */
@Entity
@Table(name = "economy_item")
public class Item {

	public static final int MAX_NAME = 50;
	public static final int MAX_USES = 99;
	/** Dos semanas. */
	public static final int MAX_DURATION_MINUTES = 20_160;
	public static final BigDecimal MIN_MULTIPLIER = new BigDecimal("1.10");
	public static final BigDecimal MAX_MULTIPLIER = new BigDecimal("10.00");

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "order_id", nullable = false, updatable = false)
	private UUID orderId;

	@Enumerated(EnumType.STRING)
	@Column(name = "item_type", nullable = false, updatable = false, length = 20)
	private ItemKind itemType;

	@Column(nullable = false, updatable = false, length = 30)
	private String effect;

	@Column(nullable = false, updatable = false, length = MAX_NAME)
	private String name;

	@Column(updatable = false)
	private Integer uses;

	@Column(name = "remaining_uses")
	private Integer remainingUses;

	@Column(name = "duration_minutes", updatable = false)
	private Integer durationMinutes;

	@Column(updatable = false, precision = 4, scale = 2)
	private BigDecimal multiplier;

	@Enumerated(EnumType.STRING)
	@Column(name = "challenge_scope", nullable = false, updatable = false, length = 20)
	private ChallengeScope challengeScope;

	@Column(name = "usable_in_exams", nullable = false, updatable = false)
	private boolean usableInExams;

	@Enumerated(EnumType.STRING)
	@Column(name = "consumption_rule", updatable = false, length = 30)
	private ConsumptionRule consumptionRule;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ItemStatus status;

	@Column(name = "acquired_at", nullable = false, updatable = false)
	private Instant acquiredAt;

	protected Item() {
	}

	/**
	 * Un ítem disponible.
	 *
	 * @param name hasta 50 caracteres, sin los espacios de las puntas
	 * @param uses de 1 a 99, o {@code null} si dura un tiempo
	 * @param durationMinutes de 1 a 20.160, o {@code null} si tiene usos
	 * @param multiplier de 1,10 a 10,00 con dos decimales: obligatorio en un multiplicador y vacío en un escudo
	 * @throws IllegalArgumentException si algo no cumple: lo manda otro módulo, y es un error de programación
	 */
	public Item(UUID accountId, UUID orderId, ItemKind kind, String name, Integer uses, Integer durationMinutes,
			BigDecimal multiplier, ChallengeScope scope, boolean usableInExams, ConsumptionRule consumptionRule,
			Instant acquiredAt) {
		this.accountId = Objects.requireNonNull(accountId);
		this.orderId = Objects.requireNonNull(orderId, "Falta la orden");
		this.itemType = Objects.requireNonNull(kind, "Falta el tipo");
		this.effect = kind.effect();
		this.name = name(name);
		if ((uses == null) == (durationMinutes == null)) {
			throw new IllegalArgumentException("Un ítem tiene usos o duración, nunca las dos cosas ni ninguna");
		}
		if (uses != null && (uses < 1 || uses > MAX_USES)) {
			throw new IllegalArgumentException("Los usos van de 1 a " + MAX_USES + ": " + uses);
		}
		if (durationMinutes != null && (durationMinutes < 1 || durationMinutes > MAX_DURATION_MINUTES)) {
			throw new IllegalArgumentException("La duración va de 1 a " + MAX_DURATION_MINUTES + " minutos: " + durationMinutes);
		}
		this.uses = uses;
		this.remainingUses = uses;
		this.durationMinutes = durationMinutes;
		this.multiplier = multiplier(kind, multiplier);
		this.challengeScope = Objects.requireNonNull(scope, "Falta en qué desafíos vale");
		this.usableInExams = usableInExams;
		this.consumptionRule = consumptionRule;
		this.status = ItemStatus.AVAILABLE;
		this.acquiredAt = Objects.requireNonNull(acquiredAt);
	}

	private static String name(String raw) {
		String trimmed = raw == null ? "" : raw.strip();
		if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > MAX_NAME) {
			throw new IllegalArgumentException("El nombre tiene de 1 a " + MAX_NAME + " caracteres");
		}
		return trimmed;
	}

	private static BigDecimal multiplier(ItemKind kind, BigDecimal value) {
		if (kind == ItemKind.SHIELD) {
			if (value != null) {
				throw new IllegalArgumentException("Un escudo no multiplica");
			}
			return null;
		}
		if (value == null || value.stripTrailingZeros().scale() > 2 || value.compareTo(MIN_MULTIPLIER) < 0
				|| value.compareTo(MAX_MULTIPLIER) > 0) {
			throw new IllegalArgumentException("Un multiplicador va de 1,10 a 10,00 con dos decimales: " + value);
		}
		return value.setScale(2);
	}

	/** Si es la misma entrega: la misma orden repetida devuelve este ítem. */
	public boolean sameOrder(UUID order) {
		return orderId.equals(order);
	}

	public UUID id() {
		return id;
	}

	public UUID accountId() {
		return accountId;
	}

	public UUID orderId() {
		return orderId;
	}

	public ItemKind itemType() {
		return itemType;
	}

	public String effect() {
		return effect;
	}

	public String name() {
		return name;
	}

	public Integer uses() {
		return uses;
	}

	public Integer remainingUses() {
		return remainingUses;
	}

	public Integer durationMinutes() {
		return durationMinutes;
	}

	public BigDecimal multiplier() {
		return multiplier;
	}

	public ChallengeScope challengeScope() {
		return challengeScope;
	}

	public boolean usableInExams() {
		return usableInExams;
	}

	public ConsumptionRule consumptionRule() {
		return consumptionRule;
	}

	public ItemStatus status() {
		return status;
	}

	public Instant acquiredAt() {
		return acquiredAt;
	}
}
