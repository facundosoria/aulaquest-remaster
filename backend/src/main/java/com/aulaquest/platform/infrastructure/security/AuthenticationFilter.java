package com.aulaquest.platform.infrastructure.security;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import com.aulaquest.platform.spi.error.DatabaseOutage;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.RequestAuthenticator;
import com.aulaquest.platform.spi.tenant.TenantScope;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Le pregunta a los {@link RequestAuthenticator} quién hace el pedido. Si alguien lo reconoce, el
 * resto del pedido corre con ese usuario y dentro de su organización.
 *
 * <p>Si no se puede comprobar, nunca es un 401, que le diría al cliente que su sesión terminó: es 503 si la
 * base no responde ({@link DatabaseOutage}) y 500 en cualquier otro caso.
 */
class AuthenticationFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(AuthenticationFilter.class);

	private final ObjectProvider<RequestAuthenticator> authenticators;
	private final HandlerExceptionResolver errors;

	AuthenticationFilter(ObjectProvider<RequestAuthenticator> authenticators, HandlerExceptionResolver errors) {
		this.authenticators = authenticators;
		this.errors = errors;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Optional<AuthenticatedUser> user;
		try {
			user = authenticators.orderedStream()
					.map(authenticator -> authenticator.authenticate(request))
					.flatMap(Optional::stream)
					.findFirst();
		} catch (RuntimeException failure) {
			log.error("No se pudo comprobar la sesión", failure);
			errors.resolveException(request, response, null, DatabaseOutage.causedBy(failure)
					? new ProblemException(ProblemType.SERVICE_UNAVAILABLE,
							"El servicio no pudo atender el pedido. Intente de nuevo en unos segundos.")
					: new ProblemException(ProblemType.INTERNAL_ERROR, "Ocurrió un error inesperado."));
			return;
		}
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
