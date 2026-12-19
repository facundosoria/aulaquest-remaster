package com.aulaquest.platform.infrastructure.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.aulaquest.platform.spi.security.PublicEndpoint;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.server.PathContainer;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;

/**
 * Las rutas que se pueden llamar sin sesión: las de los endpoints anotados con
 * {@link PublicEndpoint}. No hay una lista aparte que mantener.
 */
@Component
class PublicEndpoints implements RequestMatcher {

	private final ApplicationContext context;
	private volatile List<Route> routes;

	PublicEndpoints(ApplicationContext context) {
		this.context = context;
	}

	@Override
	public boolean matches(HttpServletRequest request) {
		PathContainer path = ServletRequestPathUtils.parseAndCache(request).pathWithinApplication();
		return routes().stream().anyMatch(route -> route.matches(request.getMethod(), path));
	}

	/** Se arma en el primer pedido: los controllers todavía no existen cuando se crea la cadena de seguridad. */
	private List<Route> routes() {
		List<Route> current = routes;
		if (current == null) {
			current = collect();
			routes = current;
		}
		return current;
	}

	private List<Route> collect() {
		RequestMappingHandlerMapping mapping =
				context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
		List<Route> found = new ArrayList<>();
		mapping.getHandlerMethods().forEach((info, handler) -> {
			if (handler.hasMethodAnnotation(PublicEndpoint.class) && info.getPathPatternsCondition() != null) {
				found.add(new Route(info.getMethodsCondition().getMethods(),
						info.getPathPatternsCondition().getPatterns()));
			}
		});
		return List.copyOf(found);
	}

	private record Route(Set<RequestMethod> methods, Set<PathPattern> patterns) {

		boolean matches(String method, PathContainer path) {
			boolean methodMatches = methods.isEmpty()
					|| methods.stream().anyMatch(candidate -> candidate.name().equals(method));
			return methodMatches && patterns.stream().anyMatch(pattern -> pattern.matches(path));
		}
	}
}
