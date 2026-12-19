package com.aulaquest.theoretical.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.theoretical.domain.rules.Json;
import com.aulaquest.theoretical.domain.rules.QuestionShapes;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;

/**
 * Lo que dice una pregunta en una versión: enunciado, {@code payload} (lo que ve el alumno) y clave. No cambia
 * nunca; la composición y el intento apuntan a ella y se corrige con ella ({@code PLAN.md} §11 n.º 156).
 * Solo se crea desde {@link Question#nextVersion}, con lo que revisó {@link QuestionShapes}.
 */
@Entity
@Immutable
@Table(name = "theoretical_question_version")
public class QuestionVersion {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "question_id", nullable = false, updatable = false)
	private UUID questionId;

	@Column(nullable = false, updatable = false)
	private int number;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private QuestionType type;

	@Column(nullable = false, updatable = false)
	private String statement;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, updatable = false)
	private String payload;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "answer_key", nullable = false, updatable = false)
	private String answerKey;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected QuestionVersion() {
	}

	QuestionVersion(UUID questionId, int number, QuestionType type, QuestionShapes.Shaped shaped, UUID by, Instant now) {
		this.questionId = Objects.requireNonNull(questionId);
		this.number = number;
		this.type = Objects.requireNonNull(type);
		this.statement = shaped.statement();
		this.payload = Json.write(shaped.payload());
		this.answerKey = Json.write(shaped.answerKey());
		this.createdBy = Objects.requireNonNull(by);
		this.createdAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID questionId() {
		return questionId;
	}

	public int number() {
		return number;
	}

	public QuestionType type() {
		return type;
	}

	public String statement() {
		return statement;
	}

	/** Lo que el alumno puede ver, antes de pasar por {@code PublicView}. */
	public JsonNode payload() {
		return Json.parse(payload);
	}

	/** La clave. Nunca va hacia un alumno salvo en la revisión con la corrección visible. */
	public JsonNode answerKey() {
		return Json.parse(answerKey);
	}

	public Instant createdAt() {
		return createdAt;
	}
}
