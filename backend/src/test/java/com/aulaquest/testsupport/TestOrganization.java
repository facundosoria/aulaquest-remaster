package com.aulaquest.testsupport;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.test.web.servlet.client.ExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.MultiValueMap;

/** Una organización de prueba, con un usuario activo de cada rol. */
public final class TestOrganization {

	private final UUID id;
	private final String slug;
	private final Map<Role, TestUser> users;
	private final RestTestClient http;
	private final Map<Role, RestTestClient> clients = new EnumMap<>(Role.class);

	TestOrganization(UUID id, String slug, Map<Role, TestUser> users, RestTestClient http) {
		this.id = id;
		this.slug = slug;
		this.users = users;
		this.http = http;
	}

	public UUID id() {
		return id;
	}

	public String slug() {
		return slug;
	}

	public TestUser user(Role role) {
		return users.get(role);
	}

	/** Un cliente HTTP con la sesión del usuario de ese rol. Entra la primera vez y después la reutiliza. */
	public RestTestClient as(Role role) {
		return clients.computeIfAbsent(role, wanted -> http.mutate()
				.defaultCookie(TestSession.ACCESS_COOKIE, signIn(wanted).accessToken())
				.build());
	}

	/** Entra de nuevo, con una sesión propia. Para los tests que prueban la sesión misma. */
	public TestSession signIn(Role role) {
		TestUser user = user(role);
		return sessionIn(login(user.email(), user.password()).expectStatus().isOk().returnResult());
	}

	/** El pedido de entrar a esta organización, sin esperar ningún resultado. */
	public RestTestClient.ResponseSpec login(String email, String password) {
		return http.post().uri("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", slug, "email", email, "password", password))
				.exchange();
	}

	public static TestSession sessionIn(ExchangeResult result) {
		MultiValueMap<String, ResponseCookie> cookies = result.getResponseCookies();
		return new TestSession(cookies.getFirst(TestSession.ACCESS_COOKIE).getValue(),
				cookies.getFirst(TestSession.REFRESH_COOKIE).getValue());
	}
}
