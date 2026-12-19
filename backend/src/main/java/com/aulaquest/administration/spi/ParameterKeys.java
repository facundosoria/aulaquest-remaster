package com.aulaquest.administration.spi;

/** Las claves de los parámetros del catálogo, para pedirlos por {@link Parameters}. */
public final class ParameterKeys {

	/** XP base por dificultad: objeto {@code {easy, medium, hard, ...}}. */
	public static final String DIFFICULTY_XP = "PAR-01";
	/** XP de desafíos personalizados: objeto {@code {low, medium, high, ...}}. */
	public static final String CUSTOM_CHALLENGE_XP = "PAR-02";
	/** Monedas por desafío: objeto {@code {mandatory, optional}}. */
	public static final String CHALLENGE_COINS = "PAR-03";
	/** Variación por calidad y tiempo, en porcentaje. */
	public static final String QUALITY_TIME_VARIATION = "PAR-04";
	/** Ajuste por uso de IA, en porcentaje. */
	public static final String AI_USE_ADJUSTMENT = "PAR-05";
	/** Precio de una vida, en monedas. */
	public static final String LIFE_PRICE = "PAR-06";
	/** Precio de equipamiento: objeto con un precio por cosmético. */
	public static final String EQUIPMENT_PRICES = "PAR-07";
	/** XP para desbloquear contenido. */
	public static final String UNLOCK_XP = "PAR-08";
	/** Curva de niveles: objeto {@code {level_1: 0, level_2: ...}}. */
	public static final String LEVEL_CURVE = "PAR-09";
	/** Muestreo de auditoría de IA, en porcentaje. De la plataforma. */
	public static final String AI_AUDIT_SAMPLING = "PAR-10";
	/** Umbral anti-fuga, en porcentaje. De la plataforma. */
	public static final String LEAK_THRESHOLD = "PAR-11";
	/** Vidas: objeto {@code {initial_lives, max_lives}}. */
	public static final String LIVES = "PAR-12";
	/** Máximo de reintentos de un desafío. */
	public static final String MAX_RETRIES = "PAR-13";
	/** Tolerancia de calibración: objeto {@code {average, dimension}}. */
	public static final String CALIBRATION_TOLERANCE = "PAR-14";
	/** Recalibración periódica: texto. */
	public static final String RECALIBRATION = "PAR-15";
	/** Retención académica, en años. */
	public static final String ACADEMIC_RETENTION_YEARS = "PAR-16";
	/** Preaviso de retención, en días. */
	public static final String RETENTION_NOTICE_DAYS = "PAR-17";
	/** Mínimo de respuestas de una encuesta. */
	public static final String SURVEY_MIN_RESPONSES = "PAR-18";
	/** Penalidad por entrega tardía, en porcentaje. */
	public static final String LATE_PENALTY = "PAR-19";
	/** Ventana de entrega tardía, en horas. */
	public static final String LATE_WINDOW_HOURS = "PAR-20";
	/** Desafíos personalizados por día y por alumno. */
	public static final String CUSTOM_CHALLENGES_PER_DAY = "PAR-22";
	/** Vencimiento de sesión, en minutos. De la plataforma. */
	public static final String SESSION_TIMEOUT_MINUTES = "PAR-24";
	/** Dominios de correo institucional: lista; vacía, sin restricción. */
	public static final String EMAIL_DOMAINS = "PAR-26";
	/** Dispositivos de confianza por usuario. De la plataforma. */
	public static final String TRUSTED_DEVICES = "PAR-27";

	private ParameterKeys() {
	}
}
