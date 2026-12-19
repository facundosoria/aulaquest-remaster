package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Una institución. Es el dueño de casi todos los datos: cada cuenta, curso o moneda es de una sola. */
@Entity
@GlobalEntity("Es la organización misma.")
@Table(name = "identity_organization")
public class Organization {

	/** El nombre corto va en la dirección de entrada de la organización y no cambia nunca. */
	private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{2,39}$");
	private static final int MAX_NAME = 160;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private Integer version;

	@Column(nullable = false, updatable = false)
	private String slug;

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private OrganizationStatus status;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** Nulo: lo que diga la instalación. Todavía no hay endpoint que lo cambie. */
	@Column(name = "email_second_factor")
	private Boolean emailSecondFactor;

	protected Organization() {
	}

	public Organization(String slug, String name, Instant now) {
		if (slug == null || !SLUG.matcher(slug).matches()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El nombre corto de la organización lleva de 3 a 40 "
					+ "caracteres: minúsculas, números y guiones, sin empezar con guion.");
		}
		if (name == null || name.isBlank() || name.strip().length() > MAX_NAME) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El nombre de la organización es obligatorio y lleva hasta " + MAX_NAME + " caracteres.");
		}
		this.slug = slug;
		this.name = name.strip();
		this.status = OrganizationStatus.ACTIVE;
		this.createdAt = now;
	}

	public void suspend() {
		this.status = OrganizationStatus.SUSPENDED;
	}

	public void activate() {
		this.status = OrganizationStatus.ACTIVE;
	}

	/** Si al entrar se pide el código por correo. La organización puede salirse de lo que dice la instalación. */
	public boolean requiresEmailSecondFactor(boolean installationDefault) {
		return emailSecondFactor != null ? emailSecondFactor : installationDefault;
	}

	public boolean isActive() {
		return status == OrganizationStatus.ACTIVE;
	}

	public UUID id() {
		return id;
	}

	public String slug() {
		return slug;
	}

	public String name() {
		return name;
	}

	public OrganizationStatus status() {
		return status;
	}
}
