package com.aulaquest.platform.infrastructure.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AllowedForOpenAttempt;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Con los términos vencidos, qué anda de todo lo que tiene la aplicación: criterios 10 y 20. Recorre los endpoints
 * registrados en Spring y le pregunta al freno de verdad; todavía nada deja frenada a una persona por HTTP.
 */
@IntegrationTest
class EndpointsFrenadosIT {

	private static final Pattern VARIABLE = Pattern.compile("\\{[^}]+}");

	/** La salida de quien quedó frenado. Sumar acá es decidir que se puede usar sin aceptar. */
	private static final String[] EXEMPT = { "GET /api/v1/auth/me", "GET /api/v1/auth/terms/acceptances",
			"POST /api/v1/auth/password/change", "POST /api/v1/auth/terms/acceptances" };

	/** Para terminar un intento propio abierto, y ninguno más. */
	private static final String[] OPEN_ATTEMPT = { "GET /api/v1/challenges/attempts/{attemptId}",
			"GET /api/v1/theoretical/attempts/{attemptId}/questions",
			"POST /api/v1/challenges/attempts/{attemptId}/submit",
			"PUT /api/v1/theoretical/attempts/{attemptId}/answers/{position}" };

	private record Endpoint(String method, String pattern, HandlerMethod handler, RequestMappingInfo info) {

		@Override
		public String toString() {
			return method + " " + pattern;
		}
	}

	private final RequestMappingHandlerMapping mapping;
	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final JdbcTemplate jdbc;

	@Autowired
	EndpointsFrenadosIT(@Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping,
			TestOrganizations organizations, DesafiosIT.Contenido contenido, JdbcTemplate jdbc) {
		this.mapping = mapping;
		this.organizations = organizations;
		this.contenido = contenido;
		this.jdbc = jdbc;
	}

	@AfterEach
	void sinSesion() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void de_todo_lo_que_pide_sesion_solo_anda_la_salida() {
		List<String> allowed = new ArrayList<>();
		AuthenticatedUser user = frozen(UUID.randomUUID(), UUID.randomUUID());

		for (Endpoint endpoint : withSession()) {
			if (passes(user, endpoint, UUID.randomUUID())) {
				allowed.add(endpoint.toString());
			}
		}

		assertThat(withSession()).hasSizeGreaterThan(100);
		assertThat(allowed).containsExactlyInAnyOrder(EXEMPT);
	}

	@Test
	void la_marca_del_intento_esta_solo_en_los_previstos_y_no_le_falta_a_ninguno_que_la_necesite() {
		Set<String> marked = new TreeSet<>();
		for (Endpoint endpoint : withSession()) {
			boolean has = endpoint.handler().hasMethodAnnotation(AllowedForOpenAttempt.class);
			if (has) {
				marked.add(endpoint.toString());
			}
			RequirePermission required = endpoint.handler().getMethodAnnotation(RequirePermission.class);
			if (endpoint.pattern().contains("{attemptId}") && required != null
					&& required.value().endsWith(".attempts.self")) {
				assertThat(has).as("%s es del intento propio y no lleva @AllowedForOpenAttempt", endpoint).isTrue();
			}
		}

		assertThat(marked).containsExactlyInAnyOrder(OPEN_ATTEMPT);
	}

	@Test
	void los_cuatro_del_intento_andan_solo_con_uno_propio_abierto() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID organization = curso.escuela().id();
		AuthenticatedUser student = frozen(curso.alumnoId(), organization);
		AuthenticatedUser other = frozen(UUID.randomUUID(), organization);
		UUID attempt = open(curso);
		List<Endpoint> four = withSession().stream()
				.filter(endpoint -> endpoint.handler().hasMethodAnnotation(AllowedForOpenAttempt.class)).toList();

		assertThat(four).hasSize(4).allSatisfy(endpoint -> {
			assertThat(passes(student, endpoint, attempt)).as("propio y abierto: %s", endpoint).isTrue();
			assertThat(passes(other, endpoint, attempt)).as("ajeno: %s", endpoint).isFalse();
			assertThat(passes(student, endpoint, UUID.randomUUID())).as("inexistente: %s", endpoint).isFalse();
		});

		// En corrección, vencido y cerrado: queda frenado como cualquiera.
		jdbc.update("update challenges_attempt set grading_requested_at = now(), grading_requested_by = 'STUDENT' "
				+ "where id = ?", attempt);
		assertNone(student, four, attempt);
		jdbc.update("update challenges_attempt set grading_requested_at = null, grading_requested_by = null, "
				+ "expires_at = now() - interval '1 minute' where id = ?", attempt);
		assertNone(student, four, attempt);
		UUID submitted = open(Desafios.curso(curso.escuela()));
		UUID owner = jdbc.queryForObject("select student_id from challenges_attempt where id = ?", UUID.class,
				submitted);
		jdbc.update("update challenges_attempt set status = 'CANCELLED', closed_at = now(), closed_by = 'STUDENT' "
				+ "where id = ?", submitted);
		assertNone(frozen(owner, organization), four, submitted);
	}

	private UUID open(Desafios.Curso curso) {
		UUID challenge = Desafios.publicado(curso, contenido, Map.of("timeLimitMinutes", 30));
		return Desafios.id(Desafios.abrir(curso.alumno(), challenge).expectStatus().isCreated());
	}

	private void assertNone(AuthenticatedUser user, List<Endpoint> endpoints, UUID attempt) {
		assertThat(endpoints).noneSatisfy(endpoint -> assertThat(passes(user, endpoint, attempt)).isTrue());
	}

	/** Todos los endpoints propios que no son públicos. */
	private List<Endpoint> withSession() {
		List<Endpoint> endpoints = new ArrayList<>();
		mapping.getHandlerMethods().forEach((info, handler) -> {
			if (!handler.getBeanType().getName().startsWith("com.aulaquest.")
					|| handler.hasMethodAnnotation(PublicEndpoint.class)
					// Los controllers de sonda que declaran los tests no son de la aplicación.
					|| handler.getBeanType().getEnclosingClass() != null) {
				return;
			}
			// Sin método HTTP no entraría en la vuelta de abajo, y quedaría fuera del control de las exenciones.
			assertThat(info.getMethodsCondition().getMethods()).as("%s no declara su método HTTP", handler)
					.isNotEmpty();
			info.getMethodsCondition().getMethods().forEach(method -> info.getPatternValues()
					.forEach(pattern -> endpoints.add(new Endpoint(method.name(), pattern, handler, info))));
		});
		return endpoints;
	}

	/** Si el freno lo deja seguir, con todos los permisos del endpoint. */
	private boolean passes(AuthenticatedUser user, Endpoint endpoint, UUID attempt) {
		String path = VARIABLE.matcher(endpoint.pattern().replace("{attemptId}", attempt.toString())).replaceAll("1");
		MockHttpServletRequest request = new MockHttpServletRequest(endpoint.method(), path);
		endpoint.info().getConsumesCondition().getConsumableMediaTypes().stream().findFirst()
				.ifPresent(type -> request.setContentType(type.toString()));
		endpoint.info().getParamsCondition().getExpressions()
				.forEach(param -> request.addParameter(param.getName(), "1"));
		RequirePermission required = endpoint.handler().getMethodAnnotation(RequirePermission.class);
		AuthenticatedUser caller = required == null ? user
				: new AuthenticatedUser(user.accountId(), user.organizationId(), user.sessionId(), user.role(),
						Set.of(required.value()), false, true);
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(caller, null, List.of()));
		return TenantScope.call(user.organizationId(), () -> {
			try {
				ServletRequestPathUtils.parseAndCache(request);
				HandlerExecutionChain chain = mapping.getHandler(request);
				assertThat(chain).as(endpoint.toString()).isNotNull();
				List<HandlerInterceptor> brake = chain.getInterceptorList().stream()
						.filter(EndpointAccessInterceptor.class::isInstance).toList();
				assertThat(brake).hasSize(1);
				return brake.getFirst().preHandle(request, new MockHttpServletResponse(), chain.getHandler());
			} catch (ProblemException e) {
				assertThat(e.type()).as(endpoint.toString()).isEqualTo(ProblemType.TERMS_NOT_ACCEPTED);
				return false;
			} catch (Exception e) {
				throw new AssertionError(endpoint.toString(), e);
			}
		});
	}

	private static AuthenticatedUser frozen(UUID account, UUID organization) {
		return new AuthenticatedUser(account, organization, UUID.randomUUID(), "STUDENT", Set.of(), false, true);
	}
}
