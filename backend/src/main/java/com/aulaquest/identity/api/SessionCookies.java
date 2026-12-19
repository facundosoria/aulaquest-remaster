package com.aulaquest.identity.api;

import java.time.Duration;

import com.aulaquest.identity.application.IdentitySettings;
import com.aulaquest.identity.application.IssuedSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Las dos cookies de la sesión. El JavaScript de la página no las puede leer ({@code HttpOnly}) y el
 * navegador no las manda en pedidos que arma otro sitio ({@code SameSite=Strict}).
 */
@Component
public class SessionCookies {

	/** Token de acceso. Viaja a toda la API. */
	public static final String ACCESS = "aq_at";
	/** Token de renovación. Viaja solo a los endpoints de sesión, para exponerlo lo menos posible. */
	public static final String REFRESH = "aq_rt";

	private static final String ACCESS_PATH = "/api";
	private static final String REFRESH_PATH = "/api/v1/auth";

	private final IdentitySettings settings;

	public SessionCookies(IdentitySettings settings) {
		this.settings = settings;
	}

	/** Los encabezados que le dejan al navegador los dos tokens de una sesión recién abierta o renovada. */
	public HttpHeaders of(IssuedSession issued) {
		return headers(cookie(ACCESS, issued.accessToken(), ACCESS_PATH, settings.accessTtl()),
				cookie(REFRESH, issued.refreshToken(), REFRESH_PATH, settings.refreshTtl()));
	}

	/** Los encabezados que le hacen borrar las dos cookies. */
	public HttpHeaders cleared() {
		return headers(cookie(ACCESS, "", ACCESS_PATH, Duration.ZERO), cookie(REFRESH, "", REFRESH_PATH, Duration.ZERO));
	}

	private static HttpHeaders headers(ResponseCookie access, ResponseCookie refresh) {
		HttpHeaders headers = new HttpHeaders();
		headers.add(HttpHeaders.SET_COOKIE, access.toString());
		headers.add(HttpHeaders.SET_COOKIE, refresh.toString());
		return headers;
	}

	private ResponseCookie cookie(String name, String value, String path, Duration maxAge) {
		return ResponseCookie.from(name, value)
				.httpOnly(true)
				.secure(settings.cookies().secure())
				.sameSite("Strict")
				.path(path)
				.maxAge(maxAge)
				.build();
	}
}
