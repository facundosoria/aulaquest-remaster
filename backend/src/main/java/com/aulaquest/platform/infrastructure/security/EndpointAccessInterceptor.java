package com.aulaquest.platform.infrastructure.security;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AllowedBeforePasswordChange;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.aulaquest.platform.spi.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Decide si el usuario puede llamar al endpoint, según la anotación que el endpoint declara.
 *
 * <p>Un endpoint propio sin anotación se rechaza siempre: nace cerrado. Que ninguno quede así lo
 * comprueba un test de arquitectura.
 */
class EndpointAccessInterceptor implements HandlerInterceptor {

	private static final String OWN_CODE = "com.aulaquest.";

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!(handler instanceof HandlerMethod endpoint)) {
			return true;
		}
		if (endpoint.hasMethodAnnotation(PublicEndpoint.class)) {
			return true;
		}
		RequirePermission required = endpoint.getMethodAnnotation(RequirePermission.class);
		if (required != null || endpoint.hasMethodAnnotation(Authenticated.class)) {
			AuthenticatedUser user = CurrentUser.require();
			if (user.passwordChangeRequired() && !endpoint.hasMethodAnnotation(AllowedBeforePasswordChange.class)) {
				throw new ProblemException(ProblemType.PASSWORD_CHANGE_REQUIRED,
						"Antes de seguir tiene que cambiar la contraseña inicial.");
			}
			if (required != null && !user.has(required.value())) {
				throw new ProblemException(ProblemType.FORBIDDEN, "No tiene permiso para realizar esta operación.");
			}
			return true;
		}
		if (endpoint.getBeanType().getName().startsWith(OWN_CODE)) {
			throw new IllegalStateException(endpoint.getShortLogMessage()
					+ " no declara quién puede llamarlo: falta @PublicEndpoint, @Authenticated o @RequirePermission.");
		}
		return true;
	}
}
