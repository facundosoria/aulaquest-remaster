package com.aulaquest.testsupport;

/** Los dos tokens de una sesión abierta, tal como llegaron en las cookies. */
public record TestSession(String accessToken, String refreshToken) {

	public static final String ACCESS_COOKIE = "aq_at";
	public static final String REFRESH_COOKIE = "aq_rt";
}
