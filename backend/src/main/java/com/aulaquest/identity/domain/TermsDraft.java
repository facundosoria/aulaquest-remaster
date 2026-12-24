package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;

/** El texto que se está escribiendo: uno por organización, solo para los administradores. Al publicarlo se borra. */
@Entity
@Table(name = "identity_terms_draft")
public class TermsDraft {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	/** Sube con cada cambio. Quien cambia, descarta o publica dice cuál leyó. */
	@Version
	private Integer revision;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false)
	private String content;

	private String summary;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected TermsDraft() {
	}

	public TermsDraft(String content, String summary, UUID by, Instant now) {
		write(content, summary, by, now);
	}

	public void write(String content, String summary, UUID by, Instant now) {
		this.content = TermsText.content(content);
		this.summary = TermsText.summary(summary);
		this.updatedBy = by;
		this.updatedAt = now;
	}

	/**
	 * Si es el que se leyó. El id hace falta además de la revisión: al descartar o publicar, el siguiente borrador
	 * vuelve a empezar en la misma revisión.
	 */
	public boolean isThe(UUID readId, int readRevision) {
		return id.equals(readId) && revision == readRevision;
	}

	public UUID id() {
		return id;
	}

	public Integer revision() {
		return revision;
	}

	public String content() {
		return content;
	}

	public String summary() {
		return summary;
	}
}
