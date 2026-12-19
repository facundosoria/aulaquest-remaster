package com.aulaquest.identity.api;

import java.util.Optional;

import com.aulaquest.identity.application.SessionService;
import com.aulaquest.identity.application.VerifiedAccess;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.RequestAuthenticator;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/** Reconoce al usuario por la cookie del token de acceso. Es lo que {@code platform} le pregunta a identity. */
@Component
public class CookieRequestAuthenticator implements RequestAuthenticator {

	/** Atributo del pedido con el vencimiento del token de acceso con el que llegó. */
	static final String ACCESS_EXPIRES_AT = "aulaquest.identity.accessExpiresAt";

	private final SessionService sessions;

	public CookieRequestAuthenticator(SessionService sessions) {
		this.sessions = sessions;
	}

	@Override
	public Optional<AuthenticatedUser> authenticate(HttpServletRequest request) {
		Cookie cookie = WebUtils.getCookie(request, SessionCookies.ACCESS);
		if (cookie == null) {
			return Optional.empty();
		}
		Optional<VerifiedAccess> verified = sessions.authenticate(cookie.getValue());
		verified.ifPresent(access -> request.setAttribute(ACCESS_EXPIRES_AT, access.accessExpiresAt()));
		return verified.map(VerifiedAccess::user);
	}
}
