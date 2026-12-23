package com.aulaquest.practical.domain.rules;

import java.util.Optional;
import java.util.UUID;

/**
 * Las referencias que {@code practical} le da a {@code grading} al encolar y que {@code grading} le devuelve: la del
 * código ({@code src:<entrega>}), la de las pruebas ({@code tests:<entrega>}) y la clave del pedido
 * ({@code att:<intento>:s<n>:j<k>}, 46 caracteres). La prueba de la solución del docente tiene las suyas:
 * {@code refsrc:<prueba>}, {@code reftests:<prueba>} y la clave {@code ref:<prueba>:r<n>:j<k>}, que el camino de las
 * entregas no reconoce, y al revés. Se leen con un parser de forma fija ({@code plan.md},
 * "Enfoque"): lo que no tiene exactamente esa forma no es una referencia, y se contesta vacío.
 *
 * <p>El UUID va en su forma de 36 caracteres en minúscula, que es como se escribe; {@code UUID.fromString} acepta
 * además formas cortas y mayúsculas, y dos textos distintos no pueden ser la misma referencia.
 *
 * @param kind         qué se pide
 * @param submissionId la entrega o, en las dos de la solución, la prueba
 */
public record SourceRef(Kind kind, UUID submissionId) {

	public enum Kind {
		/** El repositorio del alumno en el commit entregado. */
		SOURCE("src:"),
		/** La plantilla en el commit congelado de la rama de pruebas. */
		TESTS("tests:"),
		/** La plantilla en {@code main}, para correrle encima la solución. */
		REFERENCE_SOURCE("refsrc:"),
		/** La plantilla en la rama de pruebas, con la solución. */
		REFERENCE_TESTS("reftests:");

		private final String prefix;

		Kind(String prefix) {
			this.prefix = prefix;
		}
	}

	/** Entregas por intento ({@code plan.md}, "Datos": {@code number} de 1 a 5). */
	public static final int MAX_SUBMISSIONS = 5;
	/** Trabajos por entrega (spec: {@code INFRA_FAILED} se reencola hasta 3 trabajos). */
	public static final int MAX_JOBS = 3;

	private static final int UUID_LENGTH = 36;

	public static SourceRef source(UUID submissionId) {
		return new SourceRef(Kind.SOURCE, submissionId);
	}

	public static SourceRef tests(UUID submissionId) {
		return new SourceRef(Kind.TESTS, submissionId);
	}

	public static SourceRef referenceSource(UUID runId) {
		return new SourceRef(Kind.REFERENCE_SOURCE, runId);
	}

	public static SourceRef referenceTests(UUID runId) {
		return new SourceRef(Kind.REFERENCE_TESTS, runId);
	}

	/** El prefijo del tipo y el UUID: {@code src:<uuid>}. */
	public String format() {
		return kind.prefix + submissionId;
	}

	public static Optional<SourceRef> parse(String ref) {
		if (ref == null) {
			return Optional.empty();
		}
		for (Kind kind : Kind.values()) {
			if (ref.startsWith(kind.prefix)) {
				return uuid(ref, kind.prefix.length(), ref.length()).map(id -> new SourceRef(kind, id));
			}
		}
		return Optional.empty();
	}

	/**
	 * La clave de un pedido de corrección: el intento, el número de la entrega (de 1 a 5) y el del trabajo de esa
	 * entrega (de 1 a 3).
	 */
	public record RequestKey(UUID attemptId, int submission, int job) {

		private static final String PREFIX = "att:";

		public RequestKey {
			if (attemptId == null || submission < 1 || submission > MAX_SUBMISSIONS || job < 1 || job > MAX_JOBS) {
				throw new IllegalArgumentException("La clave de un pedido lleva un intento, una entrega de 1 a "
						+ MAX_SUBMISSIONS + " y un trabajo de 1 a " + MAX_JOBS + ".");
			}
		}

		/** {@code att:<uuid>:s<n>:j<k>}. */
		public String format() {
			return PREFIX + attemptId + ":s" + submission + ":j" + job;
		}

		public boolean isLastJob() {
			return job == MAX_JOBS;
		}

		/** La del trabajo que sigue de la misma entrega; no hay después del tercero. */
		public RequestKey nextJob() {
			if (isLastJob()) {
				throw new IllegalStateException("Una entrega tiene como mucho " + MAX_JOBS + " trabajos.");
			}
			return new RequestKey(attemptId, submission, job + 1);
		}

		public static Optional<RequestKey> parse(String key) {
			// att: + 36 + :s + un dígito + :j + un dígito
			int tail = PREFIX.length() + UUID_LENGTH;
			if (key == null || key.length() != tail + 6 || !key.startsWith(PREFIX) || !key.startsWith(":s", tail)
					|| !key.startsWith(":j", tail + 3)) {
				return Optional.empty();
			}
			int submission = key.charAt(tail + 2) - '0';
			int job = key.charAt(tail + 5) - '0';
			if (submission < 1 || submission > MAX_SUBMISSIONS || job < 1 || job > MAX_JOBS) {
				return Optional.empty();
			}
			return uuid(key, PREFIX.length(), tail).map(attempt -> new RequestKey(attempt, submission, job));
		}
	}

	/**
	 * La clave de un trabajo de la prueba de la solución: la prueba, la vuelta y el trabajo de esa vuelta. La vuelta 3
	 * es la repetición de la primera cuando las dos corridas para publicar usaron imágenes distintas: con la clave de
	 * la primera, {@code grading} devolvería el trabajo viejo.
	 */
	public record ReferenceKey(UUID runId, int round, int job) {

		public static final int MAX_ROUNDS = 3;
		private static final String PREFIX = "ref:";

		public ReferenceKey {
			if (runId == null || round < 1 || round > MAX_ROUNDS || job < 1 || job > MAX_JOBS) {
				throw new IllegalArgumentException("La clave de una prueba lleva la prueba, una vuelta de 1 a "
						+ MAX_ROUNDS + " y un trabajo de 1 a " + MAX_JOBS + ".");
			}
		}

		/** {@code ref:<uuid>:r<n>:j<k>}. */
		public String format() {
			return PREFIX + runId + ":r" + round + ":j" + job;
		}

		public static Optional<ReferenceKey> parse(String key) {
			int tail = PREFIX.length() + UUID_LENGTH;
			if (key == null || key.length() != tail + 6 || !key.startsWith(PREFIX) || !key.startsWith(":r", tail)
					|| !key.startsWith(":j", tail + 3)) {
				return Optional.empty();
			}
			int round = key.charAt(tail + 2) - '0';
			int job = key.charAt(tail + 5) - '0';
			if (round < 1 || round > MAX_ROUNDS || job < 1 || job > MAX_JOBS) {
				return Optional.empty();
			}
			return uuid(key, PREFIX.length(), tail).map(run -> new ReferenceKey(run, round, job));
		}
	}

	/** Un UUID escrito con sus 36 caracteres, en minúscula, entre {@code from} y {@code to}. */
	private static Optional<UUID> uuid(String text, int from, int to) {
		if (to - from != UUID_LENGTH) {
			return Optional.empty();
		}
		for (int i = from; i < to; i++) {
			char c = text.charAt(i);
			int position = i - from;
			boolean dash = position == 8 || position == 13 || position == 18 || position == 23;
			if (dash ? c != '-' : (c < '0' || c > '9') && (c < 'a' || c > 'f')) {
				return Optional.empty();
			}
		}
		return Optional.of(UUID.fromString(text.substring(from, to)));
	}
}
