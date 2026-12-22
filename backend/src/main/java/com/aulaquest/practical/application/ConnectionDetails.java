package com.aulaquest.practical.application;

import java.time.Instant;
import java.util.UUID;

/** La conexión de la organización vista desde afuera, sin ningún secreto. */
public record ConnectionDetails(String provider, String status, String accountLogin, long installationId,
		UUID connectedBy, Instant connectedAt) {
}
