package com.aulaquest.ai.infrastructure.config;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * La configuración de IA de la instalación ({@code aulaquest.ai.*}). Sin configurar, {@code provider} es
 * {@code none} y no sale nada. Con {@code openai-compatible} la aplicación no arranca sin dirección, modelo, clave y
 * tarifa; la dirección es {@code https}, o {@code http} a {@code localhost}, que {@link AiConfig} solo acepta con el
 * perfil {@code local} o {@code test}. {@code scripted} es el proveedor de los tests.
 *
 * <p><b>La clave no se muestra</b>: ni en {@code toString} ni en los mensajes de error, que tampoco repiten la
 * dirección (podría traer una credencial).
 *
 * @param apiKey la clave del proveedor; en blanco es sin clave
 * @param usdPer1kTokens dólares por 1.000 tokens, de entrada o de salida
 * @param maxOutputTokens la salida máxima de una respuesta, hasta 512
 */
@ConfigurationProperties("aulaquest.ai")
public record AiProperties(
		@DefaultValue(AiProperties.NONE) String provider,
		String baseUrl,
		String model,
		String apiKey,
		BigDecimal usdPer1kTokens,
		@DefaultValue("512") int maxOutputTokens,
		@DefaultValue("PT6S") Duration tutorTimeout,
		@DefaultValue Retry retry,
		@DefaultValue Breaker breaker,
		@DefaultValue Ceilings ceilings) {

	public static final String NONE = "none";
	public static final String OPENAI_COMPATIBLE = "openai-compatible";
	public static final String SCRIPTED = "scripted";

	private static final int MAX_KEY = 4_096;
	private static final int MAX_OUTPUT = 512;

	public record Retry(@DefaultValue("3") int maxAttempts, @DefaultValue("PT0.2S") Duration backoff) {
		public Retry {
			require(maxAttempts >= 1 && !backoff.isNegative(), "retry: al menos un intento y una espera no negativa");
		}
	}

	/** @param failureRate porcentaje de fallas que lo abre */
	public record Breaker(@DefaultValue("5") int minCalls, @DefaultValue("50") int failureRate,
			@DefaultValue("PT30S") Duration openWait) {
		public Breaker {
			require(minCalls >= 1 && failureRate >= 1 && failureRate <= 100 && !openWait.isNegative(),
					"breaker: min-calls desde 1, failure-rate de 1 a 100 y open-wait no negativo");
		}
	}

	/**
	 * Lo máximo que un administrador puede fijar para su organización. {@code userDailyCalls} es el de los mensajes
	 * al tutor por alumno y día. El de tokens por usuario y día (600.000) es una propuesta: 200 mensajes por 3.000
	 * tokens estimados.
	 */
	public record Ceilings(@DefaultValue("20000") int orgDailyCalls, @DefaultValue("20000000") long orgDailyTokens,
			@DefaultValue("50") BigDecimal orgDailyCostUsd, @DefaultValue("200") int userDailyCalls,
			@DefaultValue("600000") long userDailyTokens, @DefaultValue("100") int tutorMessagesPerChallenge) {

		/** Más que esto no entra en las columnas de los contadores con margen. */
		private static final BigDecimal MAX_COST = new BigDecimal("100000");

		@ConstructorBinding
		public Ceilings {
			require(orgDailyCalls >= 0 && orgDailyTokens >= 0 && orgDailyCostUsd.signum() >= 0 && userDailyCalls >= 0
					&& userDailyTokens >= 0 && tutorMessagesPerChallenge >= 0, "ceilings: ningún techo es negativo");
			require(orgDailyCostUsd.compareTo(MAX_COST) <= 0, "ceilings: org-daily-cost-usd hasta 100000");
		}

		/** Con el techo de tokens por usuario de fábrica. */
		public Ceilings(int orgDailyCalls, long orgDailyTokens, BigDecimal orgDailyCostUsd, int userDailyCalls,
				int tutorMessagesPerChallenge) {
			this(orgDailyCalls, orgDailyTokens, orgDailyCostUsd, userDailyCalls, 600_000, tutorMessagesPerChallenge);
		}
	}

	public AiProperties {
		provider = provider == null || provider.isBlank() ? NONE : provider.strip();
		baseUrl = blankToNull(baseUrl);
		model = blankToNull(model);
		apiKey = blankToNull(apiKey);
		require(NONE.equals(provider) || OPENAI_COMPATIBLE.equals(provider) || SCRIPTED.equals(provider),
				"provider: " + NONE + " u " + OPENAI_COMPATIBLE);
		require(maxOutputTokens >= 1 && maxOutputTokens <= MAX_OUTPUT, "max-output-tokens: de 1 a " + MAX_OUTPUT);
		require(tutorTimeout.isPositive(), "tutor-timeout: un plazo positivo");
		// Un carácter de control en la clave haría que el cliente HTTP la repitiera en su error.
		require(apiKey == null || apiKey.length() <= MAX_KEY && apiKey.chars().allMatch(c -> c > 0x20 && c < 0x7F),
				"api-key: solo caracteres ASCII visibles, sin espacios");
		if (OPENAI_COMPATIBLE.equals(provider)) {
			require(baseUrl != null, "Falta aulaquest.ai.base-url");
			require(model != null, "Falta aulaquest.ai.model");
			require(apiKey != null, "Falta la clave del proveedor (AULAQUEST_AI_API_KEY)");
			require(usdPer1kTokens != null && usdPer1kTokens.signum() > 0,
					"Falta aulaquest.ai.usd-per-1k-tokens: la tarifa, mayor que cero");
			requireSafeUrl(baseUrl);
		}
	}

	/** Si la dirección es {@code http}, que {@link #requireSafeUrl} solo admite a la propia máquina. */
	boolean isPlainHttp() {
		return baseUrl != null && baseUrl.regionMatches(true, 0, "http:", 0, 5);
	}

	private static void requireSafeUrl(String value) {
		String problem = "base-url: https (o http a localhost, en desarrollo), sin usuario, consulta ni fragmento";
		URI url;
		try {
			url = new URI(value);
		} catch (URISyntaxException invalid) {
			throw new IllegalArgumentException(problem);
		}
		String host = url.getHost();
		require(host != null && url.getRawUserInfo() == null && url.getRawQuery() == null
				&& url.getRawFragment() == null, problem);
		boolean local = host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
		require("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()) && local,
				problem);
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalArgumentException(message);
		}
	}

	@Override
	public String toString() {
		return "AiProperties[provider=" + provider + ", model=" + model + ", apiKey="
				+ (apiKey == null ? "sin configurar" : "configurada") + "]";
	}
}
