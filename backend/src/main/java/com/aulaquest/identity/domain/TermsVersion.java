package com.aulaquest.identity.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** Un texto publicado. No se edita ni se borra: para corregirlo se publica otra versión. */
@Entity
@Table(name = "identity_terms_version")
public class TermsVersion {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false, updatable = false)
	private int number;

	@Column(nullable = false, updatable = false)
	private String content;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "content_sha256", nullable = false, updatable = false, length = 64)
	private String contentSha256;

	@Column(updatable = false)
	private String summary;

	@Column(name = "published_by", nullable = false, updatable = false)
	private UUID publishedBy;

	@Column(name = "published_at", nullable = false, updatable = false)
	private Instant publishedAt;

	/** Desde cuándo tiene que haberla aceptado quien ya tenía cuenta. */
	@Column(name = "required_from", nullable = false, updatable = false)
	private Instant requiredFrom;

	protected TermsVersion() {
	}

	/** @param previous la última publicada, o {@code null} si es la primera */
	public static TermsVersion publish(TermsDraft draft, TermsVersion previous, int graceDays, UUID by, Instant now) {
		if (previous != null && draft.summary() == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"Desde la segunda versión hace falta el resumen de cambios.");
		}
		TermsVersion version = new TermsVersion();
		version.number = previous == null ? 1 : previous.number + 1;
		version.content = draft.content();
		version.contentSha256 = sha256(draft.content());
		version.summary = draft.summary();
		version.publishedBy = by;
		version.publishedAt = now;
		version.requiredFrom = now.plus(Duration.ofDays(graceDays));
		return version;
	}

	private static String sha256(String content) {
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public UUID id() {
		return id;
	}

	public int number() {
		return number;
	}

	public String content() {
		return content;
	}

	public String summary() {
		return summary;
	}

	public UUID publishedBy() {
		return publishedBy;
	}

	public Instant publishedAt() {
		return publishedAt;
	}

	public Instant requiredFrom() {
		return requiredFrom;
	}
}
