package com.aulaquest.platform.infrastructure.web;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Un parámetro de consulta con U+0000, en el nombre o en el valor, es 400 ({@code PLAN.md} §11 n.º 221). En una URL
 * el carácter solo puede venir como {@code %00}, así que se mira la consulta tal como llegó: pedirle los parámetros al
 * servidor los interpretaría, y una codificación inválida o más de 1.000 parámetros harían fallar pedidos que ni
 * los leen. En la ruta lo rechaza Tomcat. Corre después de los demás interceptores: quien no puede entrar recibe su
 * 401 o su 403.
 */
@Configuration
class StorableParameters implements WebMvcConfigurer, HandlerInterceptor {

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).order(Ordered.LOWEST_PRECEDENCE);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		String query = request.getQueryString();
		if (query != null && query.contains("%00")) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"Un parámetro tiene un carácter nulo (U+0000), que no se puede guardar.");
		}
		return true;
	}
}
