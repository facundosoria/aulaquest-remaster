package com.aulaquest.theoretical.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.theoretical.domain.rules.Json;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * Una pregunta que recibió un intento al abrirse: su posición, la versión, cuánto vale y el orden mostrado de
 * emparejar y ordenar (guardado, el mismo en cada pedido). Al corregir, lo obtenido; una sola vez.
 */
@Entity
@Table(name = "theoretical_attempt_question")
public class AttemptQuestion {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "attempt_id", nullable = false, updatable = false)
	private UUID attemptId;

	@Column(nullable = false, updatable = false)
	private int position;

	@Column(name = "question_version_id", nullable = false, updatable = false)
	private UUID questionVersionId;

	@Column(nullable = false, updatable = false, precision = 5, scale = 2)
	private BigDecimal points;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "display_order", updatable = false)
	private String displayOrder;

	@Column(precision = 6, scale = 2)
	private BigDecimal earned;

	@Column(length = 2000)
	private String feedback;

	protected AttemptQuestion() {
	}

	/** @param displayOrder los ids en el orden que ve el alumno, o {@code null} si el tipo no mezcla */
	public AttemptQuestion(UUID attemptId, int position, UUID questionVersionId, BigDecimal points,
			List<String> displayOrder) {
		this.attemptId = Objects.requireNonNull(attemptId);
		this.position = position;
		this.questionVersionId = Objects.requireNonNull(questionVersionId);
		this.points = Objects.requireNonNull(points);
		if (displayOrder != null) {
			ArrayNode ids = JsonNodeFactory.instance.arrayNode();
			displayOrder.forEach(ids::add);
			this.displayOrder = Json.write(ids);
		}
	}

	/** Lo obtenido, una sola vez: el intento se corrige una vez. */
	public void grade(BigDecimal earned) {
		if (this.earned != null) {
			throw new IllegalStateException("La pregunta " + position + " del intento ya se corrigió");
		}
		this.earned = Objects.requireNonNull(earned);
	}

	/** Lo que puso el docente a una abierta, una sola vez. */
	public void mark(BigDecimal points, String feedback) {
		grade(points);
		this.feedback = feedback;
	}

	public String feedback() {
		return feedback;
	}

	public UUID attemptId() {
		return attemptId;
	}

	public int position() {
		return position;
	}

	public UUID questionVersionId() {
		return questionVersionId;
	}

	public BigDecimal points() {
		return points;
	}

	public List<String> displayOrder() {
		if (displayOrder == null) {
			return null;
		}
		JsonNode ids = Json.parse(displayOrder);
		return ids.valueStream().map(id -> id.stringValue("")).toList();
	}

	public BigDecimal earned() {
		return earned;
	}
}
