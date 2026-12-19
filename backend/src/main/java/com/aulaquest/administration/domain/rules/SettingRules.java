package com.aulaquest.administration.domain.rules;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Si un valor sirve para un ajuste de la organización ({@code SYS-*}). No lanza: devuelve la lista
 * de errores, vacía si el valor se acepta. Salen de {@code SystemSettingRules} de
 * {@code services/backoffice}.
 */
public final class SettingRules {

	public static final String LANGUAGE = "SYS-01";
	public static final String TIME_ZONE = "SYS-02";
	public static final String DATE_TIME_FORMAT = "SYS-03";
	public static final String NUMBER_LOCALE = "SYS-04";
	public static final String REPORT_LIMITS = "SYS-05";
	public static final String LOGO = "SYS-07";
	public static final String FAVICON = "SYS-08";
	public static final String DEFAULT_CHART = "SYS-09";

	public static final Set<String> KEYS =
			Set.of(LANGUAGE, TIME_ZONE, DATE_TIME_FORMAT, NUMBER_LOCALE, REPORT_LIMITS, LOGO, FAVICON, DEFAULT_CHART);

	static final int MAX_IMAGE_BYTES = 512 * 1024;
	static final int MAX_PATTERN_LENGTH = 40;
	static final int MAX_REPORT_DAYS = 366;

	private static final Set<String> LANGUAGES = Set.of("es", "en", "pt");
	private static final Set<String> CHARTS = Set.of("donut", "bar", "bar-horizontal", "table");
	/** Solo letras de fecha y hora y separadores, con día, mes y año. */
	private static final Pattern DATE_TIME_PATTERN = Pattern.compile("(?=.*d)(?=.*M)(?=.*y)[dMyHhmsa /.:,-]+");
	private static final Pattern LOCALE_TAG = Pattern.compile("[a-z]{2}-[A-Z]{2}");
	private static final Set<Locale> NUMBER_LOCALES = Set.copyOf(Arrays.asList(NumberFormat.getAvailableLocales()));
	private static final List<String> REPORT_FIELDS = List.of("min_days", "default_days", "max_days");

	private static final Pattern LOGO_URL = Pattern.compile("data:image/(svg\\+xml|png|webp);base64,([A-Za-z0-9+/]+={0,2})");
	private static final Pattern FAVICON_URL =
			Pattern.compile("data:image/(svg\\+xml|png|webp|x-icon|vnd\\.microsoft\\.icon);base64,([A-Za-z0-9+/]+={0,2})");
	/** Lo que ocupa en base64 una imagen del tamaño máximo, más el encabezado. */
	private static final int MAX_DATA_URL_LENGTH = 4 * ((MAX_IMAGE_BYTES + 2) / 3) + 64;
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
	private static final byte[] ICO = {0x00, 0x00, 0x01, 0x00};
	private static final byte[] RIFF = "RIFF".getBytes(StandardCharsets.US_ASCII);
	private static final byte[] WEBP = "WEBP".getBytes(StandardCharsets.US_ASCII);

	private static final Pattern SVG_ROOT = Pattern.compile("<svg[\\s/>]", Pattern.CASE_INSENSITIVE);
	/**
	 * Lo que puede ejecutar código dentro de un SVG. Se busca después de resolver las referencias
	 * numéricas ({@code &#106;}) y sin espacios dentro de {@code javascript:}, como lo lee un navegador.
	 * Una declaración de entidades ({@code <!ENTITY}) se rechaza entera: podría armar cualquiera de estas.
	 */
	private static final Pattern SVG_ACTIVE_CONTENT = Pattern.compile(
			"<\\s*script|[\\s/\"']on[a-z]+\\s*=|j\\s*a\\s*v\\s*a\\s*s\\s*c\\s*r\\s*i\\s*p\\s*t\\s*:|<\\s*foreignObject|<!ENTITY",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern CHARACTER_REFERENCE = Pattern.compile("&#(x[0-9a-f]+|[0-9]+);?", Pattern.CASE_INSENSITIVE);

	private SettingRules() {
	}

	/** @throws IllegalArgumentException si la clave no es de un ajuste: quien llama tenía que saberlo */
	public static List<RuleError> check(String key, Object value) {
		if (!KEYS.contains(key)) {
			throw new IllegalArgumentException("No es un ajuste: " + key);
		}
		if (value == null) {
			return key.equals(LOGO) || key.equals(FAVICON) ? List.of() : List.of(RuleError.ofValue("Falta el valor."));
		}
		List<RuleError> errors = new ArrayList<>();
		switch (key) {
			case LANGUAGE -> oneOf(value, LANGUAGES, "Tiene que ser es, en o pt.", errors);
			case DEFAULT_CHART -> oneOf(value, CHARTS, "Tiene que ser donut, bar, bar-horizontal o table.", errors);
			case TIME_ZONE -> {
				if (!(value instanceof String zone) || !ZoneId.getAvailableZoneIds().contains(zone)) {
					errors.add(RuleError.ofValue("Tiene que ser una zona horaria IANA, como America/Argentina/Cordoba."));
				}
			}
			case DATE_TIME_FORMAT -> {
				if (!(value instanceof String pattern) || pattern.length() > MAX_PATTERN_LENGTH
						|| !DATE_TIME_PATTERN.matcher(pattern).matches() || !isFormatterPattern(pattern)) {
					errors.add(RuleError.ofValue("Tiene que ser un formato de hasta " + MAX_PATTERN_LENGTH
							+ " caracteres con día, mes y año, como dd/MM/yyyy HH:mm."));
				}
			}
			case NUMBER_LOCALE -> {
				if (!(value instanceof String tag) || !LOCALE_TAG.matcher(tag).matches()
						|| !NUMBER_LOCALES.contains(Locale.forLanguageTag(tag))) {
					errors.add(RuleError.ofValue("Tiene que ser un idioma y país soportado, como es-AR."));
				}
			}
			case REPORT_LIMITS -> checkReportLimits(value, errors);
			case LOGO -> checkImage(value, LOGO_URL, "SVG, PNG o WebP", errors);
			case FAVICON -> checkImage(value, FAVICON_URL, "SVG, PNG, WebP o ICO", errors);
			default -> throw new IllegalStateException(key);
		}
		return List.copyOf(errors);
	}

	private static void oneOf(Object value, Set<String> allowed, String message, List<RuleError> errors) {
		if (!(value instanceof String text) || !allowed.contains(text)) {
			errors.add(RuleError.ofValue(message));
		}
	}

	private static boolean isFormatterPattern(String pattern) {
		try {
			DateTimeFormatter.ofPattern(pattern);
			return true;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	private static void checkReportLimits(Object value, List<RuleError> errors) {
		if (!(value instanceof Map<?, ?> limits) || !limits.keySet().equals(Set.copyOf(REPORT_FIELDS))) {
			errors.add(RuleError.ofValue("Tiene que ser un objeto con min_days, default_days y max_days."));
			return;
		}
		long[] days = new long[REPORT_FIELDS.size()];
		for (int i = 0; i < days.length; i++) {
			String field = REPORT_FIELDS.get(i);
			BigDecimal decimal = limits.get(field) instanceof Number number ? Numbers.decimalOf(number) : null;
			if (decimal == null || !Numbers.isWhole(decimal) || decimal.compareTo(BigDecimal.ONE) < 0
					|| decimal.compareTo(BigDecimal.valueOf(MAX_REPORT_DAYS)) > 0) {
				errors.add(RuleError.ofField(field, "Tiene que ser un número entero de días, de 1 a " + MAX_REPORT_DAYS + "."));
				return;
			}
			days[i] = decimal.longValueExact();
		}
		if (days[0] > days[1] || days[1] > days[2]) {
			errors.add(RuleError.ofValue("Tiene que cumplir min_days <= default_days <= max_days."));
		}
	}

	private static void checkImage(Object value, Pattern dataUrl, String kinds, List<RuleError> errors) {
		String expected = "Tiene que ser null o una imagen " + kinds + " de hasta 512 KB en un data: URL en base64.";
		if (!(value instanceof String text) || text.length() > MAX_DATA_URL_LENGTH) {
			errors.add(RuleError.ofValue(expected));
			return;
		}
		Matcher matcher = dataUrl.matcher(text);
		if (!matcher.matches()) {
			errors.add(RuleError.ofValue(expected));
			return;
		}
		byte[] image;
		try {
			image = Base64.getDecoder().decode(matcher.group(2));
		} catch (IllegalArgumentException e) {
			errors.add(RuleError.ofValue("El base64 de la imagen no es válido."));
			return;
		}
		if (image.length == 0 || image.length > MAX_IMAGE_BYTES) {
			errors.add(RuleError.ofValue(expected));
			return;
		}
		if (!isWhatItSays(matcher.group(1), image)) {
			errors.add(RuleError.ofValue("La imagen no es lo que dice ser, o es un SVG con contenido activo."));
		}
	}

	private static boolean isWhatItSays(String subtype, byte[] image) {
		return switch (subtype) {
			case "png" -> startsWith(image, PNG, 0);
			case "webp" -> startsWith(image, RIFF, 0) && startsWith(image, WEBP, 8);
			case "x-icon", "vnd.microsoft.icon" -> startsWith(image, ICO, 0);
			case "svg+xml" -> isSafeSvg(new String(image, StandardCharsets.UTF_8));
			default -> false;
		};
	}

	/** Que sea un SVG y no traiga nada que ejecute código. */
	static boolean isSafeSvg(String svg) {
		String resolved = CHARACTER_REFERENCE.matcher(svg).replaceAll(reference -> {
			String number = reference.group(1);
			int codePoint;
			try {
				codePoint = number.startsWith("x") || number.startsWith("X")
						? Integer.parseInt(number.substring(1), 16) : Integer.parseInt(number);
			} catch (NumberFormatException e) {
				return "";
			}
			return Character.isValidCodePoint(codePoint) ? Matcher.quoteReplacement(Character.toString(codePoint)) : "";
		});
		return SVG_ROOT.matcher(resolved).find() && !SVG_ACTIVE_CONTENT.matcher(resolved).find();
	}

	private static boolean startsWith(byte[] image, byte[] prefix, int offset) {
		if (image.length < offset + prefix.length) {
			return false;
		}
		for (int i = 0; i < prefix.length; i++) {
			if (image[offset + i] != prefix[i]) {
				return false;
			}
		}
		return true;
	}
}
