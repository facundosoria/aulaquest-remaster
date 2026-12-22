package com.aulaquest.ai.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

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
 * Un turno de la conversación del tutor en un intento: lo que escribió el alumno o lo que respondió el tutor. Se
 * guarda tal cual (se sanea al salir hacia el proveedor) y no cambia.
 */
@Entity(name = "AiTutorMessage")
@Table(name = "ai_tutor_message")
public class TutorMessage {

	/** En code points, como el {@code char_length} de la columna. */
	public static final int MAX_TEXT = 8_000;

	/** El orden alfabético importa: a igual hora, primero va el alumno. */
	public enum Role {
		STUDENT, TUTOR
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "attempt_id", nullable = false, updatable = false)
	private UUID attemptId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private Role role;

	@Column(nullable = false, updatable = false, columnDefinition = "text")
	private String text;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected TutorMessage() {
	}

	/**
	 * @throws IllegalArgumentException si el texto está vacío, pasa {@link #MAX_TEXT} o tiene un carácter que
	 *     PostgreSQL no guarda ({@code NUL} o un sustituto suelto)
	 */
	public TutorMessage(UUID attemptId, UUID challengeId, UUID studentId, Role role, String text, Instant now) {
		this.attemptId = Objects.requireNonNull(attemptId);
		this.challengeId = Objects.requireNonNull(challengeId);
		this.studentId = Objects.requireNonNull(studentId);
		this.role = Objects.requireNonNull(role);
		Objects.requireNonNull(text, "Falta el texto");
		if (text.isEmpty() || text.codePointCount(0, text.length()) > MAX_TEXT) {
			throw new IllegalArgumentException("El texto de un turno va de 1 a " + MAX_TEXT + " caracteres");
		}
		if (text.codePoints().anyMatch(code -> code == 0 || (code >= 0xD800 && code <= 0xDFFF))) {
			throw new IllegalArgumentException("El texto tiene un carácter que no se puede guardar");
		}
		this.text = text;
		this.createdAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public Role role() {
		return role;
	}

	public String text() {
		return text;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
