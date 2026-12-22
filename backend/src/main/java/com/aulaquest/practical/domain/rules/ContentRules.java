package com.aulaquest.practical.domain.rules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.aulaquest.grading.spi.GradingProfile;

/**
 * Lo que el docente puede guardar como contenido de un desafío práctico (spec, "Contenido de un desafío práctico";
 * criterio 7). Lo que no cumple es 400 {@code validation-error}.
 *
 * <ul>
 *   <li>Repositorio plantilla: {@code cuenta/nombre}, con la forma de {@link GitNames}; la cuenta es la de la conexión
 *       de la organización, sin distinguir mayúsculas (GitHub tampoco las distingue), y se guarda como la tiene la
 *       conexión.</li>
 *   <li>Perfil: la clave de un {@link GradingProfile} que se ofrezca ({@code java21-junit}). Tiempo y memoria,
 *       opcionales, entre el mínimo y el máximo del perfil: es lo que {@code grading} acepta al encolar
 *       ({@code grading.spi.GradingRequest}); fuera de eso, la entrega del alumno fallaría.</li>
 *   <li>Suites: de 1 a 50 (el tope de un resultado en {@code grading}), con ids distintos. El id,
 *       {@code [A-Za-z0-9][A-Za-z0-9._-]{0,63}} sin punto final, como el viejo
 *       ({@code services/sandbox/api/src/main/java/ar/edu/utn/frc/tup/p4/grading/domain/manifest/ManifestSuite.java:29}
 *       y {@code :49}).</li>
 *   <li>Selectores: de 1 a 100 por suite ({@code ManifestSuite.java:23} y {@code :26}), sin repetir dentro de la suite
 *       ({@code services/sandbox/runner/src/main/java/ar/edu/utn/frc/tup/p4/runner/suites/SuiteSpec.java:105-107}),
 *       de 1 a 300 caracteres (puntos de código) de una línea que se ve entera: letras, marcas, dígitos, signos,
 *       símbolos y el espacio común. El viejo pedía identificadores de Java sin
 *       caracteres invisibles ({@code SuiteSpec.java:80-91}); acá hay perfiles que no son de Java, y qué es un
 *       selector válido para cada uno lo decide el worker.</li>
 *   <li>Tiempo de la suite: de 1 s al máximo del perfil (el viejo, de 1 a 3.600, {@code ManifestSuite.java:72}).
 *       Puntos: un entero de 1 a 1.000.</li>
 *   <li>Las suites ocupan como mucho 256 KiB en UTF-8, medidas de las dos formas en que se guardan: el plan de
 *       corrida ({@link RunPlan#json}, con el tope de {@code grading.spi.GradingRequest}) y la columna {@code jsonb}
 *       ({@link RunPlan#storedBytes}, que es más larga que la lista compacta).</li>
 * </ul>
 */
public final class ContentRules {

	public static final int MAX_SUITES = 50;
	public static final int MAX_SUITE_ID = 64;
	public static final int MAX_SELECTORS = 100;
	public static final int MAX_SELECTOR = 300;
	public static final int MIN_SUITE_TIMEOUT_SECONDS = 1;
	public static final int MIN_POINTS = 1;
	public static final int MAX_POINTS = 1_000;
	public static final int MAX_SUITES_BYTES = 256 * 1024;

	private ContentRules() {
	}

	/** Una suite tal como llega; los números pueden venir nulos. */
	public record SuiteInput(String id, List<String> selectors, Integer timeoutSeconds, Integer points) {
	}

	/** El contenido tal como llega. */
	public record ContentInput(String templateRepository, String profile, Integer timeoutSeconds, Integer memoryMb,
			List<SuiteInput> suites) {
	}

	/**
	 * El contenido revisado.
	 *
	 * @param templateOwner  la cuenta, escrita como en la conexión
	 * @param timeoutSeconds {@code null} es el de por defecto del perfil
	 * @param memoryMb       {@code null} es la de por defecto del perfil
	 */
	public record CheckedContent(String templateOwner, String templateName, GradingProfile profile,
			Integer timeoutSeconds, Integer memoryMb, List<PlanSuite> suites) {
	}

	/** @param accountLogin la cuenta de GitHub de la conexión de la organización */
	public static CheckedContent check(ContentInput input, String accountLogin) {
		if (input == null) {
			throw Texts.invalid("Falta el contenido.");
		}
		String name = templateName(input.templateRepository(), accountLogin);
		GradingProfile profile = profile(input.profile());
		Integer timeout = within(input.timeoutSeconds(), profile.minTimeoutSeconds(), profile.maxTimeoutSeconds(),
				"El tiempo");
		Integer memory = within(input.memoryMb(), profile.minMemoryMb(), profile.maxMemoryMb(), "La memoria");
		List<PlanSuite> suites = suites(input.suites(), profile);
		if (RunPlan.bytes(suites) > MAX_SUITES_BYTES || RunPlan.storedBytes(suites) > MAX_SUITES_BYTES) {
			throw Texts.invalid("Las suites ocupan como mucho " + MAX_SUITES_BYTES + " bytes.");
		}
		return new CheckedContent(accountLogin, name, profile, timeout, memory, suites);
	}

	private static String templateName(String repository, String accountLogin) {
		if (!GitNames.isAccount(accountLogin)) {
			throw new IllegalArgumentException("La cuenta de la conexión no tiene la forma de una cuenta de GitHub.");
		}
		if (repository == null) {
			throw Texts.invalid("Falta el repositorio plantilla.");
		}
		int slash = repository.indexOf('/');
		if (slash < 0 || slash != repository.lastIndexOf('/')) {
			throw Texts.invalid("El repositorio plantilla se escribe cuenta/nombre.");
		}
		String owner = repository.substring(0, slash);
		String name = repository.substring(slash + 1);
		if (!GitNames.isAccount(owner) || !owner.equalsIgnoreCase(accountLogin)) {
			throw Texts.invalid("El repositorio plantilla tiene que ser de la cuenta de GitHub conectada.");
		}
		if (!GitNames.isRepository(name)) {
			throw Texts.invalid("El nombre del repositorio plantilla tiene de 1 a " + GitNames.MAX_REPOSITORY
					+ " letras, dígitos, punto, guion o guion bajo.");
		}
		return name;
	}

	private static GradingProfile profile(String key) {
		if (key == null) {
			throw Texts.invalid("Falta el perfil de ejecución.");
		}
		GradingProfile profile = GradingProfile.byKey(key)
				.orElseThrow(() -> Texts.invalid("El perfil de ejecución no existe."));
		if (!profile.isOffered()) {
			throw Texts.invalid("El perfil de ejecución todavía no está disponible.");
		}
		return profile;
	}

	private static Integer within(Integer requested, int min, int max, String what) {
		if (requested != null && (requested < min || requested > max)) {
			throw Texts.invalid(what + " va de " + min + " a " + max + " en este perfil.");
		}
		return requested;
	}

	private static List<PlanSuite> suites(List<SuiteInput> given, GradingProfile profile) {
		// Primero la cantidad: no se revisa suite por suite lo que no va a entrar.
		if (given == null || given.isEmpty() || given.size() > MAX_SUITES) {
			throw Texts.invalid("El contenido lleva de 1 a " + MAX_SUITES + " suites.");
		}
		Set<String> ids = new HashSet<>();
		List<PlanSuite> suites = new ArrayList<>(given.size());
		for (SuiteInput suite : given) {
			if (suite == null) {
				throw Texts.invalid("Una suite vino vacía.");
			}
			String id = suiteId(suite.id());
			if (!ids.add(id)) {
				throw Texts.invalid("Hay dos suites con el mismo id.");
			}
			Integer timeout = suite.timeoutSeconds();
			if (timeout == null || timeout < MIN_SUITE_TIMEOUT_SECONDS || timeout > profile.maxTimeoutSeconds()) {
				throw Texts.invalid("El tiempo de una suite va de " + MIN_SUITE_TIMEOUT_SECONDS + " a "
						+ profile.maxTimeoutSeconds() + " segundos en este perfil.");
			}
			Integer points = suite.points();
			if (points == null || points < MIN_POINTS || points > MAX_POINTS) {
				throw Texts.invalid("Los puntos de una suite van de " + MIN_POINTS + " a " + MAX_POINTS + ".");
			}
			suites.add(new PlanSuite(id, selectors(suite.selectors()), timeout, points));
		}
		return List.copyOf(suites);
	}

	private static String suiteId(String id) {
		if (id == null || id.isEmpty() || id.length() > MAX_SUITE_ID || !Texts.onlyAscii(id, "._-")
				|| !Texts.isAsciiLetterOrDigit(id.charAt(0)) || id.endsWith(".")) {
			throw Texts.invalid("El id de una suite tiene de 1 a " + MAX_SUITE_ID
					+ " letras, dígitos, ., _ o -, empieza con letra o dígito y no termina en punto.");
		}
		return id;
	}

	private static List<String> selectors(List<String> given) {
		if (given == null || given.isEmpty() || given.size() > MAX_SELECTORS) {
			throw Texts.invalid("Una suite lleva de 1 a " + MAX_SELECTORS + " selectores.");
		}
		Set<String> seen = new HashSet<>();
		for (String selector : given) {
			// El largo en unidades UTF-16 nunca es menor que en puntos de código: lo que pasa el doble no se recorre.
			if (selector == null || selector.isEmpty() || selector.length() > 2 * MAX_SELECTOR
					|| Texts.length(selector) > MAX_SELECTOR) {
				throw Texts.invalid("Un selector tiene de 1 a " + MAX_SELECTOR + " caracteres.");
			}
			if (!Texts.isVisibleLine(selector)) {
				throw Texts.invalid("Un selector es una línea de texto, sin caracteres de control ni invisibles.");
			}
			if (!seen.add(selector)) {
				throw Texts.invalid("Un selector está repetido en su suite.");
			}
		}
		return List.copyOf(given);
	}
}
