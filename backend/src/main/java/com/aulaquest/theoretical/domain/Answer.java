package com.aulaquest.theoretical.domain;

import java.time.Instant;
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

/** La respuesta del alumno a una pregunta de su intento. Guardarla otra vez la reemplaza. */
@Entity
@Table(name = "theoretical_answer")
public class Answer {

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

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private String answer;

	@Column(name = "saved_at", nullable = false)
	private Instant savedAt;

	protected Answer() {
	}

	/** @param answer ya revisada por {@code QuestionShapes.answer} */
	public Answer(UUID attemptId, int position, JsonNode answer, Instant now) {
		this.attemptId = Objects.requireNonNull(attemptId);
		this.position = position;
		replace(answer, now);
	}

	public void replace(JsonNode answer, Instant now) {
		this.answer = Json.write(Objects.requireNonNull(answer));
		this.savedAt = Objects.requireNonNull(now);
	}

	public int position() {
		return position;
	}

	public JsonNode answer() {
		return Json.parse(answer);
	}

	/** De una respuesta abierta: si escribió algo. En blanco es lo mismo que sin responder. */
	public boolean hasText() {
		return !answer().path("text").stringValue("").isBlank();
	}

	public Instant savedAt() {
		return savedAt;
	}
}
