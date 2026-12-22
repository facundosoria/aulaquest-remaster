package com.aulaquest.practical.infrastructure.github;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * La configuración ya revisada. Con los datos de la App vacíos, Git queda apagado; a medias, o con una URL que no es
 * {@code https}, la aplicación no arranca (criterio 6). Los errores nombran la propiedad y nunca su valor ni la causa.
 *
 * @param app vacío si la App no está configurada
 */
record GitHubSettings(Optional<GitHubApp> app, URI apiUrl, URI webUrl, DownloadHosts downloadHosts, Duration timeout) {

	private static final String PREFIX = "aulaquest.practical.github.";
	private static final Duration MAX_TIMEOUT = Duration.ofMinutes(1);
	private static final int MAX_SECRET_FILE_BYTES = 16 * 1024;

	static GitHubSettings of(GitHubAppProperties properties) {
		boolean localhost = properties.allowInsecureLocalhost();
		Duration timeout = properties.timeout();
		if (timeout == null || timeout.toMillis() < 1 || timeout.compareTo(MAX_TIMEOUT) > 0) {
			throw invalid("timeout", "tiene que ser mayor que cero y de hasta un minuto");
		}
		return new GitHubSettings(app(properties), baseUrl("api-url", properties.apiUrl(), localhost),
				baseUrl("web-url", properties.webUrl(), localhost), hosts(properties.downloadHosts(), localhost), timeout);
	}

	private static Optional<GitHubApp> app(GitHubAppProperties properties) {
		GitSecret privateKey = secret("private-key", properties.privateKey(), properties.privateKeyFile());
		GitSecret clientSecret = secret("client-secret", properties.clientSecret(), properties.clientSecretFile());
		Map<String, Boolean> present = new LinkedHashMap<>();
		present.put("app-id", isPresent(properties.appId()));
		present.put("app-slug", isPresent(properties.appSlug()));
		present.put("client-id", isPresent(properties.clientId()));
		present.put("private-key", !privateKey.isBlank());
		present.put("client-secret", !clientSecret.isBlank());
		if (!present.containsValue(true)) {
			return Optional.empty();
		}
		List<String> missing = present.entrySet().stream().filter(entry -> !entry.getValue())
				.map(entry -> PREFIX + entry.getKey()).toList();
		if (!missing.isEmpty()) {
			throw new IllegalStateException("La GitHub App está configurada a medias. Falta: "
					+ String.join(", ", missing) + ".");
		}
		return Optional.of(new GitHubApp(
				matching("app-id", properties.appId(), "[1-9][0-9]{0,18}"),
				matching("app-slug", properties.appSlug(), "[A-Za-z0-9](?:[A-Za-z0-9-]{0,98}[A-Za-z0-9])?"),
				matching("client-id", properties.clientId(), "[A-Za-z0-9._-]{1,100}"),
				AppPrivateKey.parse(privateKey).orElseThrow(() -> invalid("private-key",
						"no es una clave privada RSA de 2048 bits o más en PEM (PKCS#1 o PKCS#8)")),
				clientSecret));
	}

	/** El de la propiedad o el del archivo; vacío si no hay ninguno de los dos. */
	private static GitSecret secret(String name, GitSecret value, GitSecret file) {
		boolean hasValue = value != null && !value.isBlank();
		if (file == null || file.isBlank()) {
			return hasValue ? new GitSecret(value.reveal().strip()) : new GitSecret("");
		}
		if (hasValue) {
			throw invalid(name, "está dos veces: queda el valor o el archivo (" + PREFIX + name + "-file), no los dos");
		}
		Optional<String> content = read(file.reveal().strip()).map(String::strip).filter(text -> !text.isEmpty());
		return new GitSecret(content.orElseThrow(() -> invalid(name + "-file",
				"no se pudo leer, está vacío o pasa de " + MAX_SECRET_FILE_BYTES + " bytes")));
	}

	/** Sin la causa: el error de un archivo que no está lleva la ruta, y ahí alguien pudo poner la clave. */
	private static Optional<String> read(String path) {
		try (InputStream in = Files.newInputStream(Path.of(path))) {
			byte[] bytes = in.readNBytes(MAX_SECRET_FILE_BYTES + 1);
			return bytes.length > MAX_SECRET_FILE_BYTES ? Optional.empty()
					: Optional.of(new String(bytes, StandardCharsets.UTF_8));
		} catch (IOException | RuntimeException e) {
			return Optional.empty();
		}
	}

	private static URI baseUrl(String name, String value, boolean insecureLocalhost) {
		try {
			URI url = new URI(value == null ? "" : value.strip());
			boolean secure = "https".equalsIgnoreCase(url.getScheme())
					|| (insecureLocalhost && DownloadHosts.isInsecureLocalhost(url));
			if (secure && url.getHost() != null && url.getRawUserInfo() == null && url.getRawQuery() == null
					&& url.getRawFragment() == null) {
				String text = url.toString();
				return URI.create(text.endsWith("/") ? text.substring(0, text.length() - 1) : text);
			}
		} catch (URISyntaxException e) {
			// Se cuenta abajo, sin el valor.
		}
		throw invalid(name, "tiene que ser una dirección https sin usuario, parámetros ni fragmento");
	}

	private static DownloadHosts hosts(List<String> hosts, boolean insecureLocalhost) {
		if (hosts == null || hosts.isEmpty() || !hosts.stream().allMatch(DownloadHosts::isHostName)) {
			throw invalid("download-hosts", "lleva uno o más nombres de host, sin esquema, puerto ni comodines");
		}
		return new DownloadHosts(hosts, insecureLocalhost);
	}

	private static String matching(String name, String value, String pattern) {
		String text = value.strip();
		if (!text.matches(pattern)) {
			throw invalid(name, "no tiene la forma esperada");
		}
		return text;
	}

	private static boolean isPresent(String value) {
		return value != null && !value.isBlank();
	}

	private static IllegalStateException invalid(String name, String problem) {
		return new IllegalStateException(PREFIX + name + " " + problem + ".");
	}
}
