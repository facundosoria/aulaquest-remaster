package com.aulaquest.roadmap.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.roadmap.domain.rules.Rule;
import com.aulaquest.roadmap.domain.rules.RuleParser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/**
 * Una sección del camino: nombre, posición, apertura opcional y regla de desbloqueo opcional. Los valores llegan
 * revisados por {@code RoadmapLimits} y la regla por {@code RuleParser}; se guarda normalizada. Está completa para un
 * alumno cuando aprobó todos sus desafíos obligatorios que no son de recuperación: eso no se guarda, lo calcula
 * {@code ProgressEvaluator}.
 */
@Entity(name = "RoadmapSection")
@Table(name = "roadmap_section")
public class Section {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "roadmap_id", nullable = false, updatable = false)
	private UUID roadmapId;

	@Column(nullable = false, length = 80)
	private String name;

	@Column(nullable = false)
	private int position;

	@Column(name = "available_from")
	private Instant availableFrom;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(columnDefinition = "jsonb")
	private String rule;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Section() {
	}

	public Section(UUID roadmapId, String name, int position, Instant availableFrom, Rule.Group rule, Instant now) {
		this.roadmapId = Objects.requireNonNull(roadmapId);
		this.createdAt = Objects.requireNonNull(now);
		replace(name, position, availableFrom, rule, now);
	}

	/** Reemplaza todo: lo que no viene queda sin valor. */
	public void replace(String name, int position, Instant availableFrom, Rule.Group rule, Instant now) {
		this.name = Objects.requireNonNull(name);
		this.position = position;
		this.availableFrom = availableFrom;
		this.rule = RuleParser.write(rule);
		this.updatedAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID roadmapId() {
		return roadmapId;
	}

	public String name() {
		return name;
	}

	public int position() {
		return position;
	}

	public Instant availableFrom() {
		return availableFrom;
	}

	/** La regla leída otra vez por {@code RuleParser}, o {@code null}. */
	public Rule.Group rule() {
		return RuleParser.read(rule);
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
