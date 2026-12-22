package com.aulaquest.platform.infrastructure.security;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.OptionalLong;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Tope de pedidos por IP sobre los endpoints de sesión. Va en la cadena de seguridad antes que los filtros que
 * miran el cuerpo, el origen y la sesión, y nada de lo anterior lee el cuerpo: un pedido rechazado no lo lee ni
 * toca la base. La IP no se escribe en los logs.
 */
class RateLimitFilter extends OncePerRequestFilter {

	/** Con la misma comparación de rutas que usa Spring para elegir el controller. */
	private static final PathPattern LIMITED = PathPatternParser.defaultInstance.parse("/api/v1/auth/**");

	private final RateLimiter limiter;
	private final ClientKey clients;
	private final HandlerExceptionResolver errors;

	RateLimitFilter(RateLimiter limiter, ClientKey clients, HandlerExceptionResolver errors) {
		this.limiter = limiter;
		this.clients = clients;
		this.errors = errors;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (LIMITED.matches(ServletRequestPathUtils.parseAndCache(request).pathWithinApplication())) {
			OptionalLong wait = limiter.acquire(clients.of(request.getRemoteAddr(),
					Collections.list(request.getHeaders("X-Forwarded-For"))));
			if (wait.isPresent()) {
				errors.resolveException(request, response, null, new ProblemException(ProblemType.TOO_MANY_ATTEMPTS,
						"Demasiados pedidos desde esta conexión. Probá de nuevo en un rato.",
						Map.of("retryAfterSeconds", wait.getAsLong())));
				return;
			}
		}
		chain.doFilter(request, response);
	}
}
