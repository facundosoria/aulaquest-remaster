package com.aulaquest.community.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.community.application.ThreadDetails.AuthorDetails;
import com.aulaquest.community.domain.ModerationKind;
import com.aulaquest.community.domain.PostStatus;
import com.aulaquest.community.domain.ReportReason;
import com.aulaquest.community.domain.ReportStatus;
import com.aulaquest.community.domain.TargetType;

/** Lo que {@code community} devuelve de la moderación, el sello docente y los reportes. */
public final class ModerationDetails {

	private ModerationDetails() {
	}

	/**
	 * Cómo quedó lo moderado.
	 *
	 * @param hidden si quedó oculto
	 * @param postStatus el estado de la publicación; {@code null} si lo moderado es una respuesta o un comentario
	 * @param actionId la línea del registro de moderación
	 */
	public record ActionResult(TargetType targetType, UUID targetId, ModerationKind action, boolean hidden,
			PostStatus postStatus, UUID actionId) {
	}

	/** Si lo validado tiene el sello docente después de pedirlo. */
	public record ValidationResult(TargetType targetType, UUID targetId, boolean validated) {
	}

	/**
	 * Un reporte. {@code targetExcerpt} es texto plano de hasta 200 caracteres de lo reportado, para que el
	 * moderador sepa de qué se trata sin abrirlo.
	 */
	public record ReportResult(UUID id, UUID cohortId, UUID postId, TargetType targetType, UUID targetId,
			ReportReason reason, String description, ReportStatus status, AuthorDetails reporter, String targetExcerpt,
			boolean targetHidden, boolean targetDeleted, String resolutionNotes, AuthorDetails resolvedBy,
			Instant resolvedAt, Instant createdAt) {
	}

	/** Una línea del registro de moderación. */
	public record ActionEntry(UUID id, UUID postId, TargetType targetType, UUID targetId, ModerationKind action,
			String reason, AuthorDetails actor, Instant createdAt) {
	}
}
