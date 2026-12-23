package com.aulaquest.grader.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * La configuración del worker, ya revisada: un archivo {@code .properties} en UTF-8 y la credencial de la variable
 * {@value #TOKEN_VARIABLE} o del archivo {@code worker.token-file}. Todo va por lo permitido: una clave que no se
 * conoce o repetida, una URL que no es {@code https} (o {@code http} a la propia máquina) o una imagen sin digest
 * frenan el arranque.
 *
 * <pre>
 * monolith.url=https://aulaquest.example
 * worker.id=grader-1
 * worker.token-file=/etc/grader/token
 * profile.java21-junit.image=registry.example/runner-java21@sha256:...
 * profile.java21-junit.max-cpus=2
 * profile.java21-junit.max-pids=512
 * profile.java21-junit.max-memory-mb=1024
 * profile.java21-junit.max-timeout-seconds=120
 * </pre>
 *
 * @param monolithUrl sin ruta, consulta ni usuario
 * @param profiles    los perfiles que este worker corre, al menos uno
 */
public record GraderConfig(URI monolithUrl, String workerId, WorkerToken token,
		Map<Profile, ProfileSettings> profiles) {

	public static final String TOKEN_VARIABLE = "AULAQUEST_GRADING_WORKER_TOKEN";

	private static final int MAX_FILE_BYTES = 64 * 1024;
	private static final String URL = "monolith.url";
	private static final String WORKER_ID = "worker.id";
	private static final String TOKEN_FILE = "worker.token-file";
	/** Como lo acepta el monolito ({@code ClaimLimits}). */
	private static final Pattern ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");
	private static final Pattern LOOPBACK = Pattern.compile("localhost|127(\\.\\d{1,3}){3}|\\[::1]");
	/** {@code [registro[:puerto]/]nombre[:etiqueta]@sha256:<64 hex>}. */
	private static final Pattern PINNED_IMAGE = Pattern.compile("[a-z0-9][a-z0-9._-]*(:[0-9]{1,5})?"
			+ "(/[a-z0-9][a-z0-9._-]*)*(:[A-Za-z0-9_][A-Za-z0-9_.-]{0,127})?@sha256:[0-9a-f]{64}");
	private static final int MAX_IMAGE_LENGTH = 512;
	private static final Pattern INTEGER = Pattern.compile("[1-9][0-9]{0,6}");
	private static final Pattern DECIMAL = Pattern.compile("[0-9]{1,2}(\\.[0-9]{1,2})?");

	public GraderConfig {
		profiles = Collections.unmodifiableMap(new EnumMap<>(profiles));
	}

	public static GraderConfig load(Path file, UnaryOperator<String> environment) throws ConfigException {
		Map<String, String> values = read(file);
		URI url = url(take(values, URL));
		String workerId = take(values, WORKER_ID);
		if (!ID.matcher(workerId).matches()) {
			throw new ConfigException(WORKER_ID + " tiene de 1 a 100 letras, dígitos, ., _ o -.");
		}
		WorkerToken token = token(values.remove(TOKEN_FILE), environment.apply(TOKEN_VARIABLE));
		Map<Profile, ProfileSettings> profiles = new EnumMap<>(Profile.class);
		for (Profile profile : Profile.values()) {
			String prefix = "profile." + profile.key() + ".";
			if (values.keySet().stream().anyMatch(key -> key.startsWith(prefix))) {
				profiles.put(profile, profile(values, prefix));
			}
		}
		if (!values.isEmpty()) {
			// Una clave desconocida puede ser una credencial pegada en una línea suelta: se nombra solo si parece clave.
			String known = values.keySet().stream()
					.filter(key -> key.startsWith("monolith.") || key.startsWith("worker.") || key.startsWith("profile."))
					.sorted().findFirst().map(key -> ": " + key).orElse("");
			throw new ConfigException("Hay claves que no se conocen" + known);
		}
		if (profiles.isEmpty()) {
			throw new ConfigException("Falta al menos un perfil (profile.<clave>.image y sus techos).");
		}
		return new GraderConfig(url, workerId, token, profiles);
	}

	private static Map<String, String> read(Path file) throws ConfigException {
		String text = readBounded(file, MAX_FILE_BYTES, "la configuración");
		Map<String, String> values = new HashMap<>();
		boolean[] repeated = new boolean[1];
		// Properties se queda con el último de una clave repetida sin avisar.
		Properties parser = new Properties() {
			private static final long serialVersionUID = 1L;

			@Override
			public synchronized Object put(Object key, Object value) {
				repeated[0] |= values.put((String) key, ((String) value).strip()) != null;
				return null;
			}
		};
		try {
			parser.load(new StringReader(text));
		} catch (IOException | IllegalArgumentException e) {
			throw new ConfigException("La configuración no es un archivo .properties válido.");
		}
		if (repeated[0]) {
			throw new ConfigException("La configuración tiene una clave repetida.");
		}
		return values;
	}

	private static String readBounded(Path file, int maxBytes, String what) throws ConfigException {
		if (!Files.isRegularFile(file)) {
			throw new ConfigException("No se puede leer " + what + ": no es un archivo.");
		}
		try (InputStream in = Files.newInputStream(file)) {
			byte[] bytes = in.readNBytes(maxBytes + 1);
			if (bytes.length > maxBytes) {
				throw new ConfigException("No se puede leer " + what + ": pasa de " + maxBytes + " bytes.");
			}
			return new String(bytes, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new ConfigException("No se puede leer " + what + ".");
		}
	}

	private static String take(Map<String, String> values, String key) throws ConfigException {
		String value = values.remove(key);
		if (value == null || value.isEmpty()) {
			throw new ConfigException("Falta " + key + ".");
		}
		return value;
	}

	private static URI url(String raw) throws ConfigException {
		URI url;
		try {
			url = new URI(raw);
		} catch (URISyntaxException e) {
			throw new ConfigException(URL + " no es una URL.");
		}
		String host = url.getHost();
		boolean secure = "https".equals(url.getScheme())
				|| "http".equals(url.getScheme()) && host != null && LOOPBACK.matcher(host).matches();
		if (host == null || !secure) {
			throw new ConfigException(URL + " tiene que ser https (http solo a localhost).");
		}
		// URI acepta cualquier número como puerto, y "host:" sin ninguno.
		if (url.getPort() == 0 || url.getPort() > 65_535 || url.getRawAuthority().endsWith(":")) {
			throw new ConfigException(URL + ": el puerto va de 1 a 65535.");
		}
		boolean bare = url.getRawUserInfo() == null && url.getRawQuery() == null && url.getRawFragment() == null
				&& (url.getRawPath().isEmpty() || "/".equals(url.getRawPath()));
		if (!bare) {
			throw new ConfigException(URL + " lleva solo el esquema, la máquina y el puerto.");
		}
		return URI.create(url.getScheme() + "://" + url.getRawAuthority());
	}

	private static WorkerToken token(String file, String variable) throws ConfigException {
		boolean fromFile = file != null && !file.isEmpty();
		boolean fromVariable = variable != null && !variable.isEmpty();
		if (fromFile == fromVariable) {
			throw new ConfigException("La credencial va en la variable " + TOKEN_VARIABLE + " o en " + TOKEN_FILE
					+ ": una de las dos, y solo una.");
		}
		if (fromVariable) {
			return WorkerToken.of(variable);
		}
		try {
			// El salto de línea final que deja un editor no es parte de la credencial.
			return WorkerToken.of(readBounded(Path.of(file), WorkerToken.MAX_LENGTH + 2, TOKEN_FILE).stripTrailing());
		} catch (InvalidPathException e) {
			throw new ConfigException(TOKEN_FILE + " no es una ruta válida.");
		}
	}

	private static ProfileSettings profile(Map<String, String> values, String prefix) throws ConfigException {
		String image = take(values, prefix + "image");
		if (!isPinned(image)) {
			throw new ConfigException(prefix + "image tiene que ser una imagen por digest (nombre@sha256:...).");
		}
		return new ProfileSettings(image, decimal(values, prefix + "max-cpus", 64),
				integer(values, prefix + "max-pids", 4096), integer(values, prefix + "max-memory-mb", 65_536),
				integer(values, prefix + "max-timeout-seconds", 600));
	}

	/** Si la imagen está fijada por digest: lo único que el worker corre. */
	public static boolean isPinned(String image) {
		return image.length() <= MAX_IMAGE_LENGTH && PINNED_IMAGE.matcher(image).matches();
	}

	private static int integer(Map<String, String> values, String key, int max) throws ConfigException {
		String value = take(values, key);
		if (!INTEGER.matcher(value).matches() || Integer.parseInt(value) > max) {
			throw new ConfigException(key + " es un entero de 1 a " + max + ".");
		}
		return Integer.parseInt(value);
	}

	private static double decimal(Map<String, String> values, String key, int max) throws ConfigException {
		String value = take(values, key);
		if (!DECIMAL.matcher(value).matches() || Double.parseDouble(value) <= 0 || Double.parseDouble(value) > max) {
			throw new ConfigException(key + " es un número mayor que 0 y de hasta " + max + ".");
		}
		return Double.parseDouble(value);
	}
}
