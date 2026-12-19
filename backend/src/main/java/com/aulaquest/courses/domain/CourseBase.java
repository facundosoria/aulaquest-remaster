package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.domain.rules.NameKeys;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Una materia de la organización ("Inglés I"). Sobre ella se crean las cohortes que la dictan cada
 * período. No se borra: se desactiva, y desactivada no recibe cohortes nuevas.
 *
 * <p>El nombre y el nombre corto no se repiten entre las materias activas de la organización,
 * comparados por su clave ({@link NameKeys}). Eso lo revisa quien guarda; la base lo asegura con un
 * índice único sobre la clave.
 */
@Entity
@Table(name = "courses_course_base")
public class CourseBase {

	public static final int MAX_NAME = 200;
	public static final int MAX_SHORT_NAME = 50;
	public static final int MAX_SHORT_DESCRIPTION = 255;
	public static final int MAX_LONG_DESCRIPTION = 4_000;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false)
	private String name;

	@Column(name = "name_key", nullable = false)
	private String nameKey;

	@Column(name = "short_name")
	private String shortName;

	@Column(name = "short_name_key")
	private String shortNameKey;

	@Column(name = "short_description")
	private String shortDescription;

	@Column(name = "long_description")
	private String longDescription;

	@Column(nullable = false)
	private boolean active;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	protected CourseBase() {
	}

	/** Nace activa. La organización la pone Hibernate al guardar. */
	public CourseBase(String name, String shortName, String shortDescription, String longDescription, UUID by,
			Instant now) {
		describe(name, shortName, shortDescription, longDescription);
		this.active = true;
		this.createdAt = now;
		this.createdBy = by;
		touch(by, now);
	}

	public void update(String name, String shortName, String shortDescription, String longDescription, UUID by,
			Instant now) {
		describe(name, shortName, shortDescription, longDescription);
		touch(by, now);
	}

	/** Activarla dos veces no es un error: queda activa. */
	public void activate(UUID by, Instant now) {
		this.active = true;
		touch(by, now);
	}

	/** Si tiene cohortes activas lo revisa quien la desactiva: la entity no las conoce. */
	public void deactivate(UUID by, Instant now) {
		this.active = false;
		touch(by, now);
	}

	private void describe(String name, String shortName, String shortDescription, String longDescription) {
		String cleanName = Texts.required(name, MAX_NAME, "El nombre de la materia");
		String key = NameKeys.of(cleanName);
		if (key == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El nombre de la materia tiene que tener letras o números.");
		}
		String cleanShortName = Texts.optional(shortName, MAX_SHORT_NAME, "El nombre corto");
		String shortKey = NameKeys.of(cleanShortName);
		if (cleanShortName != null && shortKey == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El nombre corto tiene que tener letras o números.");
		}
		this.name = cleanName;
		this.nameKey = key;
		this.shortName = cleanShortName;
		this.shortNameKey = shortKey;
		this.shortDescription = Texts.optional(shortDescription, MAX_SHORT_DESCRIPTION, "La descripción corta");
		this.longDescription = Texts.optional(longDescription, MAX_LONG_DESCRIPTION, "La descripción larga");
	}

	private void touch(UUID by, Instant now) {
		this.updatedAt = now;
		this.updatedBy = by;
	}

	public UUID id() {
		return id;
	}

	public String name() {
		return name;
	}

	public String nameKey() {
		return nameKey;
	}

	public String shortName() {
		return shortName;
	}

	/** {@code null} si no tiene nombre corto. */
	public String shortNameKey() {
		return shortNameKey;
	}

	public String shortDescription() {
		return shortDescription;
	}

	public String longDescription() {
		return longDescription;
	}

	public boolean isActive() {
		return active;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
