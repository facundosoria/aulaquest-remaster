package com.aulaquest.grading.domain.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

import com.aulaquest.grading.spi.GradingProfile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.ObjectReadContext;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;

/**
 * Los topes de un pedido de corrección (spec de {@code grading}, "Pedido"; criterio 3). Lo que no cumple es un
 * error de programación de quien encola: {@link IllegalArgumentException}, nunca una respuesta HTTP.
 *
 * <ul>
 *   <li>{@code requester}: de 1 a 30 letras minúsculas ASCII.</li>
 *   <li>{@code requestKey}: de 1 a 100 caracteres; las referencias, de 1 a 500. Contados como {@code varchar(n)}
 *       (puntos de código) y sin caracteres de control ni pares sustitutos sueltos: se guardan tal cual.</li>
 *   <li>Tiempo y memoria: entre el mínimo y el máximo del perfil; sin valor, el de por defecto.</li>
 *   <li>Plan de corrida: hasta 256 KiB en UTF-8 ({@code services/sandbox/api/.../grading/domain/manifest/GradingManifest.java:49}),
 *       un objeto JSON (lo lee un parser, no una expresión regular), sin claves repetidas y sin nada después.</li>
 * </ul>
 */
public final class RequestLimits {

	public static final int MAX_REQUESTER = 30;
	public static final int MAX_KEY = 100;
	public static final int MAX_REFERENCE = 500;
	public static final int MAX_RUN_PLAN_BYTES = 256 * 1024;

	/**
	 * Claves repetidas rechazadas: dos lectores del mismo JSON (el monolito y el worker) no pueden quedarse con
	 * valores distintos de la misma clave.
	 */
	private static final JsonFactory JSON = JsonFactory.builder()
			.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
			.build();

	private RequestLimits() {
	}

	/** El pedido revisado, con el tiempo y la memoria ya resueltos y el hash de todos sus datos. */
	public record CheckedRequest(String requester, String requestKey, UUID studentId, GradingProfile profile,
			int timeoutSeconds, int memoryMb, String sourceRef, String testsRef, String runPlanJson, String hash) {
	}

	public static CheckedRequest check(String requester, String requestKey, UUID studentId, GradingProfile profile,
			Integer timeoutSeconds, Integer memoryMb, String sourceRef, String testsRef, String runPlanJson) {
		requester(requester);
		text(requestKey, "requestKey", MAX_KEY);
		text(sourceRef, "sourceRef", MAX_REFERENCE);
		text(testsRef, "testsRef", MAX_REFERENCE);
		if (profile == null) {
			throw new IllegalArgumentException("Falta el perfil.");
		}
		int timeout = within(timeoutSeconds, profile.minTimeoutSeconds(), profile.defaultTimeoutSeconds(),
				profile.maxTimeoutSeconds(), "timeoutSeconds");
		int memory = within(memoryMb, profile.minMemoryMb(), profile.defaultMemoryMb(), profile.maxMemoryMb(),
				"memoryMb");
		runPlan(runPlanJson);
		MessageDigest digest = Texts.sha256();
		Texts.add(digest, requester);
		Texts.add(digest, requestKey);
		Texts.add(digest, studentId == null ? null : studentId.toString());
		Texts.add(digest, profile.key());
		Texts.add(digest, Integer.toString(timeout));
		Texts.add(digest, Integer.toString(memory));
		Texts.add(digest, sourceRef);
		Texts.add(digest, testsRef);
		Texts.add(digest, runPlanJson);
		return new CheckedRequest(requester, requestKey, studentId, profile, timeout, memory, sourceRef, testsRef,
				runPlanJson, Texts.hex(digest));
	}

	/** De 1 a 30 letras minúsculas ASCII. */
	public static String requester(String requester) {
		if (requester == null || requester.isEmpty() || requester.length() > MAX_REQUESTER) {
			throw new IllegalArgumentException("El requester tiene de 1 a " + MAX_REQUESTER + " letras.");
		}
		for (int i = 0; i < requester.length(); i++) {
			char c = requester.charAt(i);
			if (c < 'a' || c > 'z') {
				throw new IllegalArgumentException("El requester son letras minúsculas ASCII.");
			}
		}
		return requester;
	}

	private static void text(String value, String field, int max) {
		if (value == null || value.isEmpty()) {
			throw new IllegalArgumentException("Falta " + field + ".");
		}
		if (!Texts.isPlain(value)) {
			throw new IllegalArgumentException(field + " tiene caracteres de control o mal formados.");
		}
		if (Texts.length(value) > max) {
			throw new IllegalArgumentException(field + " tiene como mucho " + max + " caracteres.");
		}
	}

	private static int within(Integer requested, int min, int byDefault, int max, String field) {
		if (requested == null) {
			return byDefault;
		}
		if (requested < min || requested > max) {
			throw new IllegalArgumentException(field + " va de " + min + " a " + max + " en este perfil.");
		}
		return requested;
	}

	private static void runPlan(String json) {
		if (json == null) {
			throw new IllegalArgumentException("Falta el plan de corrida.");
		}
		// Primero el tope: no se parsea lo que no va a entrar.
		if (json.length() > MAX_RUN_PLAN_BYTES || json.getBytes(StandardCharsets.UTF_8).length > MAX_RUN_PLAN_BYTES) {
			throw new IllegalArgumentException("El plan de corrida tiene como mucho " + MAX_RUN_PLAN_BYTES + " bytes.");
		}
		if (!Texts.isWellFormed(json)) {
			throw new IllegalArgumentException("El plan de corrida tiene caracteres mal formados.");
		}
		try (JsonParser parser = JSON.createParser(ObjectReadContext.empty(), json)) {
			if (parser.nextToken() != JsonToken.START_OBJECT) {
				throw new IllegalArgumentException("El plan de corrida tiene que ser un objeto JSON.");
			}
			parser.skipChildren();
			if (parser.nextToken() != null) {
				throw new IllegalArgumentException("El plan de corrida tiene algo después del objeto.");
			}
		} catch (JacksonException e) {
			throw new IllegalArgumentException("El plan de corrida no es JSON válido: " + e.getOriginalMessage(), e);
		}
	}
}
