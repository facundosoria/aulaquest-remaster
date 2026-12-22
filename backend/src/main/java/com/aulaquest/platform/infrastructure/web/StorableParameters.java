package com.aulaquest.platform.infrastructure.web;

import java.util.Arrays;
import java.util.Map;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Lo mismo que {@code UnstorableTextAdvice} hace con los cuerpos, para los parámetros de consulta y de ruta: uno con
 * U+0000 es 400 ({@code PLAN.md} §11 n.º 221). Corre después de los demás interceptores: quien no puede entrar recibe
 * su 401 o su 403.
 */
@Configuration
class StorableParameters implements WebMvcConfigurer, HandlerInterceptor {

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).order(Ordered.LOWEST_PRECEDENCE);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		request.getParameterMap().forEach((name, values) -> {
			requireStorable(name);
			Arrays.stream(values).forEach(StorableParameters::requireStorable);
		});
		if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> path) {
			path.values().forEach(value -> requireStorable(String.valueOf(value)));
		}
		return true;
	}

	private static void requireStorable(String value) {
		if (value.indexOf('\0') >= 0) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"Un parámetro tiene un carácter nulo (U+0000), que no se puede guardar.");
		}
	}
}
