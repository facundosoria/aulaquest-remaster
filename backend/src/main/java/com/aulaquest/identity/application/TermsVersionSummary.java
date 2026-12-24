package com.aulaquest.identity.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Una versión publicada, para el administrador.
 *
 * @param accepted cuántas cuentas activadas aceptaron esa o una posterior
 * @param missing a cuántas cuentas activadas les falta
 */
public record TermsVersionSummary(int version, Instant publishedAt, UUID publishedBy, Instant requiredFrom,
		long accepted, long missing) {
}
