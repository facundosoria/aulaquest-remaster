package com.aulaquest.platform.spi.security;

import java.util.Optional;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** El usuario del pedido en curso. */
public final class CurrentUser {

	private CurrentUser() {
	}

	public static Optional<AuthenticatedUser> find() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
			return Optional.of(user);
		}
		return Optional.empty();
	}

	public static AuthenticatedUser require() {
		return find().orElseThrow(() -> new ProblemException(ProblemType.UNAUTHENTICATED,
				"Hace falta iniciar sesión para esta operación."));
	}
}
