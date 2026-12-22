package com.aulaquest.practical.api.dto;

import java.net.URI;
import java.time.Instant;

import com.aulaquest.practical.application.ConnectionLink;

public record ConnectionLinkResponse(URI installUrl, Instant expiresAt) {

	public static ConnectionLinkResponse of(ConnectionLink link) {
		return new ConnectionLinkResponse(link.installUrl(), link.expiresAt());
	}
}
