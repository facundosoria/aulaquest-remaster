package com.aulaquest.identity.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Una organización publicó una versión de sus términos.
 *
 * @param requiredFrom desde cuándo es obligatoria para quien ya tenía cuenta
 */
public record TermsPublished(UUID organizationId, int version, Instant requiredFrom, UUID publishedBy,
		Instant occurredAt) {
}
