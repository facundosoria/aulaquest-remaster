package com.aulaquest.platform.infrastructure.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.filter.OncePerRequestFilter;

/** Aplica {@link OriginPolicy} antes de mirar la sesión. */
class OriginCheckFilter extends OncePerRequestFilter {

	private final OriginPolicy policy;
	private final AccessDeniedHandler accessDeniedHandler;

	OriginCheckFilter(OriginPolicy policy, AccessDeniedHandler accessDeniedHandler) {
		this.policy = policy;
		this.accessDeniedHandler = accessDeniedHandler;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String origin = request.getHeader(HttpHeaders.ORIGIN);
		if (!policy.allows(request.getMethod(), origin)) {
			accessDeniedHandler.handle(request, response,
					new AccessDeniedException("Pedido que modifica desde un origen no permitido: " + origin));
			return;
		}
		chain.doFilter(request, response);
	}
}
