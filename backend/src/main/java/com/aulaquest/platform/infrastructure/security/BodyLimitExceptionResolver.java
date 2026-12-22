package com.aulaquest.platform.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

/**
 * Si {@link BodyLimitFilter} cortó la lectura, la excepción que llegue (tal cual, o envuelta como "cuerpo
 * ilegible") se responde como 413. No escribe el error: se lo pide al manejador de siempre.
 */
class BodyLimitExceptionResolver implements HandlerExceptionResolver, Ordered {

	private final HandlerExceptionResolver errors;

	BodyLimitExceptionResolver(HandlerExceptionResolver errors) {
		this.errors = errors;
	}

	@Override
	public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response, Object handler,
			Exception exception) {
		if (request.getAttribute(BodyLimitFilter.EXCEEDED) == null) {
			return null;
		}
		return errors.resolveException(request, response, handler, BodyLimitFilter.tooLarge());
	}

	@Override
	public int getOrder() {
		return HIGHEST_PRECEDENCE;
	}
}
