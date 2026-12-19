package com.aulaquest.identity.infrastructure;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.aulaquest.identity.application.IdentitySettings;
import com.aulaquest.identity.domain.port.AccessTokens;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Token de acceso como JWT firmado con HMAC-SHA256.
 *
 * <p>Solo se acepta el encabezado exacto que se emite: un token que declare otro algoritmo (o
 * ninguno) no pasa, sin importar qué firma traiga.
 */
@Component
public class JwtAccessTokens implements AccessTokens {

	static final int MIN_SECRET_BYTES = 32;

	private static final String HMAC = "HmacSHA256";
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String HEADER = encode("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));

	private final byte[] secret;

	public JwtAccessTokens(IdentitySettings settings) {
		String configured = settings.jwt().secret();
		if (configured == null || configured.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
			throw new IllegalStateException("aulaquest.identity.jwt.secret tiene que tener al menos "
					+ MIN_SECRET_BYTES + " bytes.");
		}
		this.secret = configured.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	public String issue(Claims claims) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("sub", claims.accountId().toString());
		payload.put("org", claims.organizationId().toString());
		payload.put("sid", claims.sessionId().toString());
		payload.put("exp", claims.expiresAt().getEpochSecond());
		String body = HEADER + "." + encode(JSON.writeValueAsBytes(payload));
		return body + "." + encode(sign(body));
	}

	@Override
	public Optional<Claims> verify(String token, Instant now) {
		if (token == null) {
			return Optional.empty();
		}
		String[] parts = token.split("\\.", -1);
		if (parts.length != 3 || !HEADER.equals(parts[0])) {
			return Optional.empty();
		}
		try {
			byte[] presented = Base64.getUrlDecoder().decode(parts[2]);
			if (!MessageDigest.isEqual(sign(parts[0] + "." + parts[1]), presented)) {
				return Optional.empty();
			}
			JsonNode payload = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
			Claims claims = new Claims(UUID.fromString(payload.required("sub").asString()),
					UUID.fromString(payload.required("org").asString()),
					UUID.fromString(payload.required("sid").asString()),
					Instant.ofEpochSecond(payload.required("exp").asLong()));
			return now.isBefore(claims.expiresAt()) ? Optional.of(claims) : Optional.empty();
		} catch (IllegalArgumentException | JacksonException malformed) {
			return Optional.empty();
		}
	}

	private byte[] sign(String body) {
		try {
			Mac mac = Mac.getInstance(HMAC);
			mac.init(new SecretKeySpec(secret, HMAC));
			return mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException | InvalidKeyException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String encode(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
