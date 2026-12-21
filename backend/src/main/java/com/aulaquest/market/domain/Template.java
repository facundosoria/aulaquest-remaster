package com.aulaquest.market.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;
import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * Una plantilla de la plataforma: el punto de partida de una oferta. Viene sembrada por la migración y
 * nadie la cambia.
 */
@Entity(name = "MarketTemplate")
@Table(name = "market_template")
@Immutable
@GlobalEntity("Las plantillas son de la plataforma, iguales para todas las organizaciones, como en el viejo "
		+ "(item_base_templates sin organización, services/market/src/main/resources/db/migration/V1__baseline.sql:48-77)")
public class Template {

	@Id
	private UUID id;

	@Column(name = "template_key", nullable = false, length = 50)
	private String templateKey;

	@Enumerated(EnumType.STRING)
	@Column(name = "item_type", nullable = false, length = 20)
	private ItemType itemType;

	@Column(nullable = false, length = 150)
	private String name;

	@Column(length = 500)
	private String description;

	@Column(name = "default_price", nullable = false)
	private int defaultPrice;

	@Column(name = "default_uses")
	private Integer defaultUses;

	@Column(name = "default_duration_minutes")
	private Integer defaultDurationMinutes;

	@Column(name = "default_multiplier", precision = 4, scale = 2)
	private BigDecimal defaultMultiplier;

	@Enumerated(EnumType.STRING)
	@Column(name = "default_challenge_scope", length = 20)
	private ChallengeScope defaultChallengeScope;

	@Column(name = "default_usable_in_exams")
	private Boolean defaultUsableInExams;

	@Enumerated(EnumType.STRING)
	@Column(name = "default_consumption_rule", length = 30)
	private ConsumptionRule defaultConsumptionRule;

	@Column(name = "default_lives_granted")
	private Integer defaultLivesGranted;

	protected Template() {
	}

	/** Lo que copia una oferta nueva si el docente no dice otra cosa. */
	public Mechanics defaults() {
		return new Mechanics(defaultUses, defaultDurationMinutes, defaultMultiplier, defaultChallengeScope,
				defaultUsableInExams, defaultConsumptionRule, defaultLivesGranted);
	}

	public UUID id() {
		return id;
	}

	public String key() {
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

	public int defaultPrice() {
		return defaultPrice;
	}
}
