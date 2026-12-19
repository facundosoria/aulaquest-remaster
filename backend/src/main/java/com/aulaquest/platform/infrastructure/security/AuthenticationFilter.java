package com.aulaquest.platform.infrastructure.security;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.RequestAuthenticator;
import com.aulaquest.platform.spi.tenant.TenantScope;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Le pregunta a los {@link RequestAuthenticator} quién hace el pedido. Si alguien lo reconoce, el
 * resto del pedido corre con ese usuario y dentro de su organización.
 */
class AuthenticationFilter extends OncePerRequestFilter {

	private final ObjectProvider<RequestAuthenticator> authenticators;

	AuthenticationFilter(ObjectProvider<RequestAuthenticator> authenticators) {
		this.authenticators = authenticators;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Optional<AuthenticatedUser> user = authenticators.orderedStream()
				.map(authenticator -> authenticator.authenticate(request))
				.flatMap(Optional::stream)
				.findFirst();
		if (user.isEmpty()) {
			chain.doFilter(request, response);
			return;
		}
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user.get(), null, List.of()));
		SecurityContextHolder.setContext(context);
		try {
			TenantScope.run(user.get().organizationId(), () -> {
				try {
					chain.doFilter(request, response);
				} catch (IOException | ServletException e) {
					throw new ChainFailure(e);
				}
			});
		} catch (ChainFailure failure) {
			if (failure.getCause() instanceof IOException io) {
				throw io;
			}
			throw (ServletException) failure.getCause();
		} finally {
			SecurityContextHolder.clearContext();
		}
	}

	/** Para sacar del lambda las excepciones declaradas de la cadena. */
	private static final class ChainFailure extends RuntimeException {

		ChainFailure(Exception cause) {
			super(cause);
		}
	}
}
