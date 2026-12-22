package com.aulaquest.practical.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.practical.application.ConnectionDetails;

/** La conexión de la organización, sin ningún secreto. Sin conexión, {@code status} es {@code NONE} y lo demás va nulo. */
public record ConnectionResponse(String provider, String status, String accountLogin, Long installationId,
		UUID connectedBy, Instant connectedAt) {

	public static final ConnectionResponse NONE = new ConnectionResponse(null, "NONE", null, null, null, null);

	public static ConnectionResponse of(ConnectionDetails connection) {
		return new ConnectionResponse(connection.provider(), connection.status(), connection.accountLogin(),
				connection.installationId(), connection.connectedBy(), connection.connectedAt());
	}
}
