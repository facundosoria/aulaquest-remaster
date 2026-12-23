package com.aulaquest.grading.domain.rules;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Los topes del resultado que manda el worker (spec de {@code grading}, "Resultado"; criterio 13). Lo que no cumple
 * es 400 {@code validation-error} y el trabajo no cambia.
 *
 * <ul>
 *   <li>El motivo va solo con {@code REJECTED}, y ahí es obligatorio: un código de 1 a 100 letras mayúsculas
 *       ASCII, dígitos o {@code _} ({@code SOURCE_TOO_LARGE}). Un resultado {@code REJECTED} no trae suites: no corrió
 *       nada.</li>
 *   <li>Hasta 50 suites, con ids distintos. El id, de 1 a 100 caracteres con los del viejo: letras y dígitos ASCII,
 *       {@code .}, {@code _} y {@code -}, empieza con letra o dígito y no termina en punto
 *       ({@code services/sandbox/runner/.../suites/SuiteSpec.java:34} y {@code :44}).</li>
 *   <li>Puntos de 0 a 1.000.000 con hasta dos decimales, y los obtenidos no pasan de los posibles; pruebas
 *       aprobadas ≤ totales ≤ 100.000.</li>
 *   <li>Cada salida, hasta 64 KiB en UTF-8 ({@code services/sandbox/grader-agent/.../run/RunnerContainer.java:36}),
 *       medida ya normalizada: sin NUL (PostgreSQL no lo guarda en {@code text}; se saca) y con cada mitad suelta de
 *       un par sustituto cambiada por U+FFFD. Lo que se mide es lo que se guarda.</li>
 *   <li>Duración de 0 a 86.400.000 ms (un día).</li>
 *   <li>La imagen, si viene: {@code sha256:} y 64 hexadecimales en minúscula.</li>
 *   <li>El motivo de una suite, si viene: de 1 a 100 letras mayúsculas ASCII o {@code _}. Se mira la forma y no una
 *       lista: un motivo nuevo del worker no puede hacer que se pierda una corrección.</li>
 * </ul>
 *
 * <p>La imagen y los motivos de suite entran al hash solo si vienen, marcados: un resultado sin ellos da el mismo hash
 * que antes de que existieran.
 */
public final class ResultLimits {

	public static final int MAX_SUITES = 50;
	public static final int MAX_SUITE_ID = 100;
	public static final int MAX_REASON = 100;
	public static final int MAX_OUTPUT_BYTES = 64 * 1024;
	public static final BigDecimal MAX_POINTS = new BigDecimal(1_000_000);
	public static final int MAX_TESTS = 100_000;
	public static final long MAX_DURATION_MS = 86_400_000L;
	/** El cuerpo del resultado, en bytes, antes de leerlo: más es 413 ({@code sbx-props:150}). */
	public static final int MAX_BODY_BYTES = 1024 * 1024;
	private static final String IMAGE_PREFIX = "sha256:";
	private static final int IMAGE_HEX = 64;
	/** Marcas de los campos optativos en el hash: {@code Texts.add} solo escribe 0 o 1 al empezar un campo. */
	private static final byte HASH_SUITE_REASON = 2;
	private static final byte HASH_IMAGE = 3;

	private ResultLimits() {
	}

	/** Una suite tal como llega; los números pueden venir nulos. */
	public record SuiteInput(String suiteId, BigDecimal earned, BigDecimal max, Integer passedTests, Integer totalTests,
			String reason) {

		public SuiteInput(String suiteId, BigDecimal earned, BigDecimal max, Integer passedTests, Integer totalTests) {
			this(suiteId, earned, max, passedTests, totalTests, null);
		}
	}

	public record CheckedSuite(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests,
			String reason) {
	}

	/** El resultado revisado, con las salidas normalizadas y el hash de todo para reconocer el mismo resultado. */
	public record CheckedResult(String reason, List<CheckedSuite> suites, String stdout, String stderr, long durationMs,
			String image, String hash) {
	}

	/** @param outcome el nombre del resultado; entra al hash. Si es {@code REJECTED} lo dice {@code rejected} */
	public static CheckedResult check(String outcome, boolean rejected, String reason, List<SuiteInput> suites,
			String stdout, String stderr, Long durationMs) {
		return check(outcome, rejected, reason, suites, stdout, stderr, durationMs, null);
	}

	/** Como el anterior, con el identificador de la imagen que corrió, que puede no venir. */
	public static CheckedResult check(String outcome, boolean rejected, String reason, List<SuiteInput> suites,
			String stdout, String stderr, Long durationMs, String image) {
		if (outcome == null) {
			throw invalid("Falta el resultado.");
		}
		String checkedReason = reason(rejected, reason);
		List<SuiteInput> given = suites == null ? List.of() : suites;
		if (rejected && !given.isEmpty()) {
			throw invalid("Un resultado REJECTED no trae suites.");
		}
		if (given.size() > MAX_SUITES) {
			throw invalid("Hasta " + MAX_SUITES + " suites.");
		}
		List<CheckedSuite> checked = new ArrayList<>(given.size());
		Set<String> ids = new HashSet<>();
		for (SuiteInput suite : given) {
			CheckedSuite one = suite(suite);
			if (!ids.add(one.suiteId())) {
				throw invalid("La suite " + one.suiteId() + " está repetida.");
			}
			checked.add(one);
		}
		String out = output(stdout, "stdout");
		String err = output(stderr, "stderr");
		if (durationMs == null || durationMs < 0 || durationMs > MAX_DURATION_MS) {
			throw invalid("La duración va de 0 a " + MAX_DURATION_MS + " ms.");
		}
		checkImage(image);
		MessageDigest digest = Texts.sha256();
		Texts.add(digest, outcome);
		Texts.add(digest, checkedReason);
		Texts.add(digest, Integer.toString(checked.size()));
		for (CheckedSuite suite : checked) {
			Texts.add(digest, suite.suiteId());
			Texts.add(digest, suite.earned().stripTrailingZeros().toPlainString());
			Texts.add(digest, suite.max().stripTrailingZeros().toPlainString());
			Texts.add(digest, Integer.toString(suite.passedTests()));
			Texts.add(digest, Integer.toString(suite.totalTests()));
			if (suite.reason() != null) {
				digest.update(HASH_SUITE_REASON);
				Texts.add(digest, suite.reason());
			}
		}
		Texts.add(digest, out);
		Texts.add(digest, err);
		Texts.add(digest, Long.toString(durationMs));
		if (image != null) {
			digest.update(HASH_IMAGE);
			Texts.add(digest, image);
		}
		return new CheckedResult(checkedReason, List.copyOf(checked), out, err, durationMs, image, Texts.hex(digest));
	}

	/**
	 * La salida como se guarda: sin NUL y con las mitades sueltas de un par sustituto cambiadas por U+FFFD;
	 * {@code null} si no vino.
	 */
	public static String normalizeOutput(String raw) {
		if (raw == null) {
			return null;
		}
		StringBuilder normalized = new StringBuilder(raw.length());
		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i);
			if (c == '\0') {
				continue;
			}
			if (Character.isHighSurrogate(c) && i + 1 < raw.length() && Character.isLowSurrogate(raw.charAt(i + 1))) {
				normalized.append(c).append(raw.charAt(++i));
			} else if (Character.isSurrogate(c)) {
				normalized.append('�');
			} else {
				normalized.append(c);
			}
		}
		return normalized.toString();
	}

	private static String reason(boolean rejected, String reason) {
		if (!rejected) {
			if (reason != null) {
				throw invalid("El motivo va solo con REJECTED.");
			}
			return null;
		}
		if (reason == null || reason.isEmpty() || reason.length() > MAX_REASON || !Texts.onlyAscii(reason, "_")
				|| !reason.equals(reason.toUpperCase(java.util.Locale.ROOT))) {
			throw invalid("Un resultado REJECTED lleva un motivo de 1 a " + MAX_REASON
					+ " letras mayúsculas, dígitos o _.");
		}
		return reason;
	}

	private static CheckedSuite suite(SuiteInput suite) {
		if (suite == null) {
			throw invalid("Una suite vino vacía.");
		}
		String id = suite.suiteId();
		if (id == null || id.isEmpty() || id.length() > MAX_SUITE_ID || !Texts.onlyAscii(id, "._-")
				|| !Character.isLetterOrDigit(id.charAt(0)) || id.endsWith(".")) {
			throw invalid("El id de una suite tiene de 1 a " + MAX_SUITE_ID
					+ " letras, dígitos, ., _ o -, empieza con letra o dígito y no termina en punto.");
		}
		BigDecimal earned = points(suite.earned(), id);
		BigDecimal max = points(suite.max(), id);
		if (earned.compareTo(max) > 0) {
			throw invalid("La suite " + id + " tiene más puntos que el máximo.");
		}
		Integer passed = suite.passedTests();
		Integer total = suite.totalTests();
		if (passed == null || total == null || passed < 0 || passed > total || total > MAX_TESTS) {
			throw invalid("En la suite " + id + ", 0 ≤ aprobadas ≤ totales ≤ " + MAX_TESTS + ".");
		}
		return new CheckedSuite(id, earned, max, passed, total, suiteReason(suite.reason(), id));
	}

	private static String suiteReason(String reason, String suiteId) {
		if (reason == null) {
			return null;
		}
		if (reason.isEmpty() || reason.length() > MAX_REASON
				|| !reason.chars().allMatch(c -> (c >= 'A' && c <= 'Z') || c == '_')) {
			throw invalid("El motivo de la suite " + suiteId + " tiene de 1 a " + MAX_REASON + " letras mayúsculas o _.");
		}
		return reason;
	}

	private static void checkImage(String image) {
		if (image == null) {
			return;
		}
		if (image.length() != IMAGE_PREFIX.length() + IMAGE_HEX || !image.startsWith(IMAGE_PREFIX)
				|| !image.substring(IMAGE_PREFIX.length()).chars()
						.allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
			throw invalid("La imagen es " + IMAGE_PREFIX + " y " + IMAGE_HEX + " hexadecimales en minúscula.");
		}
	}

	private static BigDecimal points(BigDecimal value, String suiteId) {
		if (value == null || value.signum() < 0 || value.compareTo(MAX_POINTS) > 0
				|| value.stripTrailingZeros().scale() > 2) {
			throw invalid("Los puntos de la suite " + suiteId + " van de 0 a 1.000.000 con hasta dos decimales.");
		}
		return value.setScale(2);
	}

	private static String output(String raw, String field) {
		String normalized = normalizeOutput(raw);
		if (normalized != null && Texts.utf8Bytes(normalized) > MAX_OUTPUT_BYTES) {
			throw invalid(field + " tiene como mucho " + MAX_OUTPUT_BYTES + " bytes en UTF-8.");
		}
		return normalized;
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
