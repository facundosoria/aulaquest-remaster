package com.aulaquest.challenges.domain.rules;

import java.time.Instant;
import java.util.Objects;

import com.aulaquest.challenges.spi.CorrectionRelease;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * La configuración de un desafío, con los límites del viejo: título de hasta 100 caracteres y
 * descripción de hasta 20.000 ({@code ec/shared/api/challenges/ChallengeTextLimits.java:10}, {@code :13});
 * reintentos de 0 a {@code PAR-13} ({@code ec/challenges/model/DefinitionValidation.java:28-29}); umbral de
 * 0 a 100, 60 por defecto ({@code ec/attempts/service/AttemptGradingPolicy.java:12}); tiempo de 1 a
 * 10.080 minutos ({@code ec/shared/api/challenges/ChallengeSettingsBody.java:60}); monedas y XP de 0 a
 * 100.000 ({@code :98}, {@code :101}).
 *
 * <p>Los textos se recortan y se cuentan en caracteres (puntos de código), no en {@code char}: una
 * sílaba hangul o un emoji es uno, como cuenta {@code varchar(100)} en PostgreSQL.
 *
 * @param timeLimitMinutes {@code null}: sin tiempo
 * @param dueAt {@code null}: sin vencimiento
 * @param coins {@code null}: las de {@code PAR-03}
 * @param xp {@code null}: la de {@code PAR-01}
 */
public record ChallengeSettings(Difficulty difficulty, boolean mandatory, int retries, int approvalThreshold,
		Integer timeLimitMinutes, Instant dueAt, Integer coins, Integer xp, CountedAttempt countedAttempt,
		CorrectionRelease correctionRelease) {

	public static final int MAX_TITLE = 100;
	public static final int MAX_DESCRIPTION = 20_000;
	public static final int DEFAULT_THRESHOLD = 60;
	public static final int MAX_TIME_LIMIT = 10_080;
	public static final int MAX_REWARD = 100_000;

	public ChallengeSettings {
		Objects.requireNonNull(countedAttempt);
		Objects.requireNonNull(correctionRelease);
		if (difficulty == null) {
			throw invalid("Falta la dificultad.");
		}
		if (retries < 0) {
			throw invalid("Los reintentos van de 0 al máximo de la organización.");
		}
		if (approvalThreshold < 0 || approvalThreshold > 100) {
			throw invalid("El umbral de aprobación va de 0 a 100.");
		}
		if (timeLimitMinutes != null && (timeLimitMinutes < 1 || timeLimitMinutes > MAX_TIME_LIMIT)) {
			throw invalid("El tiempo por intento va de 1 a " + MAX_TIME_LIMIT + " minutos.");
		}
		if (coins != null && (coins < 0 || coins > MAX_REWARD)) {
			throw invalid("Las monedas van de 0 a " + MAX_REWARD + ".");
		}
		if (xp != null && (xp < 0 || xp > MAX_REWARD)) {
			throw invalid("La XP va de 0 a " + MAX_REWARD + ".");
		}
	}

	/** Lo que vale si no se dice: sin reintentos, umbral 60, la mejor nota, la corrección al aprobar. */
	public static ChallengeSettings defaults(Difficulty difficulty) {
		return new ChallengeSettings(difficulty, false, 0, DEFAULT_THRESHOLD, null, null, null, null,
				CountedAttempt.BEST, CorrectionRelease.ON_PASS);
	}

	/** Los reintentos contra el techo de {@code PAR-13} vigente. */
	public ChallengeSettings withinRetryCeiling(int maxRetries) {
		if (retries > maxRetries) {
			throw invalid("Los reintentos van de 0 a " + maxRetries + " (PAR-13).");
		}
		return this;
	}

	/** Un vencimiento recién puesto tiene que estar en el futuro. */
	public static Instant futureDueAt(Instant dueAt, Instant now) {
		if (dueAt != null && !dueAt.isAfter(now)) {
			throw invalid("El vencimiento tiene que estar en el futuro.");
		}
		return dueAt;
	}

	/** Obligatorio, recortado, de 1 a 100 caracteres. */
	public static String title(String raw) {
		String title = raw == null ? "" : raw.strip();
		if (title.isEmpty()) {
			throw invalid("Falta el título.");
		}
		if (length(title) > MAX_TITLE) {
			throw invalid("El título tiene como mucho " + MAX_TITLE + " caracteres.");
		}
		return title;
	}

	/** Opcional, recortada, de hasta 20.000 caracteres; vacía es sin descripción. Texto plano. */
	public static String description(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String description = raw.strip();
		if (length(description) > MAX_DESCRIPTION) {
			throw invalid("La descripción tiene como mucho " + MAX_DESCRIPTION + " caracteres.");
		}
		return description;
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
