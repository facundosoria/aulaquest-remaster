package com.aulaquest.identity.infrastructure;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import com.aulaquest.identity.application.IdentitySettings;
import com.aulaquest.identity.domain.port.AccessTokens.Claims;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAccessTokensTest {

	private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");
	private static final Claims CLAIMS =
			new Claims(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), NOW.plusSeconds(600));

	private final JwtAccessTokens tokens = withSecret("una-clave-de-prueba-de-32-bytes-o-mas");

	@Test
	void un_token_emitido_se_verifica_y_devuelve_lo_que_llevaba() {
		assertThat(tokens.verify(tokens.issue(CLAIMS), NOW)).contains(CLAIMS);
	}

	@Test
	void vencido_no_pasa() {
		String token = tokens.issue(CLAIMS);

		assertThat(tokens.verify(token, CLAIMS.expiresAt().minusSeconds(1))).isPresent();
		assertThat(tokens.verify(token, CLAIMS.expiresAt())).isEmpty();
	}

	@Test
	void firmado_con_otra_clave_no_pasa() {
		String foreign = withSecret("otra-clave-distinta-de-32-bytes-o-mas").issue(CLAIMS);

		assertThat(tokens.verify(foreign, NOW)).isEmpty();
	}

	@Test
	void con_el_contenido_cambiado_no_pasa() {
		String[] parts = tokens.issue(CLAIMS).split("\\.");
		String otherAccount = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
				.replace(CLAIMS.accountId().toString(), UUID.randomUUID().toString());

		assertThat(tokens.verify(parts[0] + "." + base64(otherAccount) + "." + parts[2], NOW)).isEmpty();
	}

	/** El ataque clásico: decir que el token no lleva firma y esperar que el servidor le crea. */
	@Test
	void que_declare_que_no_lleva_firma_no_pasa() {
		String[] parts = tokens.issue(CLAIMS).split("\\.");
		String unsigned = base64("{\"alg\":\"none\",\"typ\":\"JWT\"}");

		assertThat(tokens.verify(unsigned + "." + parts[1] + ".", NOW)).isEmpty();
		assertThat(tokens.verify(unsigned + "." + parts[1] + "." + parts[2], NOW)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "no-es-un-token", "a.b", "a.b.c", "a.b.c.d", "..", "%%%.%%%.%%%"})
	void cualquier_otra_cosa_no_pasa_y_no_rompe(String garbage) {
		assertThat(tokens.verify(garbage, NOW)).isEmpty();
	}

	@Test
	void sin_clave_o_con_una_corta_la_aplicacion_no_arranca() {
		assertThatThrownBy(() -> withSecret(null)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> withSecret("corta")).isInstanceOf(IllegalStateException.class);
	}

	private static JwtAccessTokens withSecret(String secret) {
		return new JwtAccessTokens(new IdentitySettings(new IdentitySettings.Jwt(secret), "https://app.aulaquest.test",
				Duration.ofMinutes(10), Duration.ofDays(7), Duration.ofSeconds(30), 4,
				new IdentitySettings.Cookies(true), new IdentitySettings.SecondFactor(false)));
	}

	private static String base64(String text) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
	}
}
