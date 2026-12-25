package com.aulaquest.platform.infrastructure.security;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AllowedBeforePasswordChange;
import com.aulaquest.platform.spi.security.AllowedBeforeTerms;
import com.aulaquest.platform.spi.security.AllowedForOpenAttempt;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.OpenAttempts;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.aulaquest.platform.spi.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Decide si el usuario puede llamar al endpoint, según la anotación que el endpoint declara.
 *
 * <p>Un endpoint propio sin anotación se rechaza siempre: nace cerrado. Que ninguno quede así lo
 * comprueba un test de arquitectura.
 */
class EndpointAccessInterceptor implements HandlerInterceptor {

	private static final String OWN_CODE = "com.aulaquest.";

	private final ObjectProvider<OpenAttempts> openAttempts;

	EndpointAccessInterceptor(ObjectProvider<OpenAttempts> openAttempts) {
		this.openAttempts = openAttempts;
	}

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
			// Después de la clave: con las dos pendientes, primero se cambia la clave y después se acepta.
			if (user.termsPending() && !allowedWithPendingTerms(request, endpoint, user)) {
				throw new ProblemException(ProblemType.TERMS_NOT_ACCEPTED,
						"Antes de seguir tiene que aceptar los términos vigentes.");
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

	/**
	 * Solo lo marcado; todo lo demás frena. Lo que lanza {@link OpenAttempts} no se atrapa: corta el pedido antes del
	 * endpoint.
	 */
	private boolean allowedWithPendingTerms(HttpServletRequest request, HandlerMethod endpoint, AuthenticatedUser user) {
		if (endpoint.hasMethodAnnotation(AllowedBeforeTerms.class)) {
			return true;
		}
		AllowedForOpenAttempt open = endpoint.getMethodAnnotation(AllowedForOpenAttempt.class);
		if (open == null) {
			return false;
		}
		UUID attemptId = pathId(request, open.value());
		OpenAttempts attempts = openAttempts.getIfAvailable();
		return attemptId != null && attempts != null && attempts.isOwnOpen(user.accountId(), attemptId);
	}

	/** El id de la ruta, convertido como lo convierte Spring; {@code null} si no está o no es un id. */
	private static UUID pathId(HttpServletRequest request, String name) {
		if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables
				&& variables.get(name) instanceof String value) {
			try {
				return UUID.fromString(value.trim());
			} catch (IllegalArgumentException notAnId) {
				return null;
			}
		}
		return null;
	}
}
