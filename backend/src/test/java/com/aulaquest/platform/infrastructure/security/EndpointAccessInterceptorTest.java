package com.aulaquest.platform.infrastructure.security;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AllowedBeforePasswordChange;
import com.aulaquest.platform.spi.security.AllowedBeforeTerms;
import com.aulaquest.platform.spi.security.AllowedForOpenAttempt;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.OpenAttempts;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El freno de los términos: criterios 10, 13 y 20 en lo que decide el interceptor. */
class EndpointAccessInterceptorTest {

	private static final UUID ACCOUNT = UUID.randomUUID();
	private static final UUID ATTEMPT = UUID.randomUUID();
	private static final OpenAttempts MINE = (account, attempt) -> account.equals(ACCOUNT) && attempt.equals(ATTEMPT);

	static class Endpoints {

		@Authenticated
		public void plain() {
		}

		@RequirePermission("x.write")
		public void permission() {
		}

		@Authenticated
		@AllowedBeforeTerms
		public void exempt() {
		}

		@Authenticated
		@AllowedBeforePasswordChange
		@AllowedBeforeTerms
		public void changePassword() {
		}

		@RequirePermission("x.self")
		@AllowedForOpenAttempt("attemptId")
		public void attempt() {
		}
	}

	@AfterEach
	void sinSesion() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void frenada_solo_pasa_por_lo_marcado() {
		signIn(true, false, "x.write");

		assertBlocked("plain", ProblemType.TERMS_NOT_ACCEPTED, null, MINE);
		assertBlocked("permission", ProblemType.TERMS_NOT_ACCEPTED, null, MINE);
		assertThat(call("exempt", null, MINE)).isTrue();
		// Sin nada pendiente, como siempre.
		signIn(false, false, "x.write");
		assertThat(call("plain", null, MINE)).isTrue();
		assertThat(call("permission", null, MINE)).isTrue();
	}

	@Test
	void con_la_clave_inicial_y_los_terminos_pendientes_primero_la_clave_y_ninguno_traba_al_otro() {
		signIn(true, true);

		assertThat(call("changePassword", null, MINE)).isTrue();
		assertBlocked("exempt", ProblemType.PASSWORD_CHANGE_REQUIRED, null, MINE);
		assertBlocked("plain", ProblemType.PASSWORD_CHANGE_REQUIRED, null, MINE);
	}

	@Test
	void el_intento_pasa_solo_si_es_propio_y_sigue_abierto() {
		signIn(true, false, "x.self");

		assertThat(call("attempt", ATTEMPT.toString(), MINE)).isTrue();
		for (String id : new String[] { null, "no-es-un-id", UUID.randomUUID().toString() }) {
			assertBlocked("attempt", ProblemType.TERMS_NOT_ACCEPTED, id, MINE);
		}
		// Nadie lo implementa.
		assertBlocked("attempt", ProblemType.TERMS_NOT_ACCEPTED, ATTEMPT.toString(), null);
		// Si falla, el pedido se corta: no pasa.
		OpenAttempts broken = (account, attempt) -> {
			throw new IllegalStateException("sin base");
		};
		assertThatThrownBy(() -> call("attempt", ATTEMPT.toString(), broken)).isInstanceOf(IllegalStateException.class);
		// Ser el intento abierto no da el permiso que no se tiene.
		signIn(true, false);
		assertBlocked("attempt", ProblemType.FORBIDDEN, ATTEMPT.toString(), MINE);
	}

	private static void signIn(boolean termsPending, boolean passwordChange, String... permissions) {
		AuthenticatedUser user = new AuthenticatedUser(ACCOUNT, UUID.randomUUID(), UUID.randomUUID(), "STUDENT",
				Set.of(permissions), passwordChange, termsPending);
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
	}

	private static void assertBlocked(String endpoint, ProblemType type, String attemptId, OpenAttempts attempts) {
		assertThatThrownBy(() -> call(endpoint, attemptId, attempts)).isInstanceOf(ProblemException.class)
				.extracting(e -> ((ProblemException) e).type()).isEqualTo(type);
	}

	private static boolean call(String endpoint, String attemptId, OpenAttempts attempts) {
		StaticListableBeanFactory beans = new StaticListableBeanFactory();
		if (attempts != null) {
			beans.addBean("openAttempts", attempts);
		}
		MockHttpServletRequest request = new MockHttpServletRequest();
		if (attemptId != null) {
			request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("attemptId", attemptId));
		}
		try {
			HandlerMethod handler = new HandlerMethod(new Endpoints(), Endpoints.class.getMethod(endpoint));
			return new EndpointAccessInterceptor(beans.getBeanProvider(OpenAttempts.class))
					.preHandle(request, new MockHttpServletResponse(), handler);
		} catch (NoSuchMethodException e) {
			throw new AssertionError(e);
		}
	}
}
