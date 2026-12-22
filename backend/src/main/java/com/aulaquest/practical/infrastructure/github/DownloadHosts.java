package com.aulaquest.practical.infrastructure.github;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A dónde se sigue una redirección de GitHub (criterio 29): una dirección absoluta, {@code https}, en el puerto de
 * siempre, sin usuario y con un host que está, igual y entero, en la lista. Se decide sobre la misma {@link URI} que
 * después se pide, así que no hay dos lecturas distintas del texto.
 */
final class DownloadHosts {

	private static final int HTTPS_PORT = 443;

	private final Set<String> hosts;
	private final boolean insecureLocalhost;

	/** @param insecureLocalhost si además se acepta {@code http://localhost}, en cualquier puerto, estando en la lista */
	DownloadHosts(List<String> hosts, boolean insecureLocalhost) {
		this.hosts = hosts.stream().map(DownloadHosts::normalized).collect(Collectors.toUnmodifiableSet());
		this.insecureLocalhost = insecureLocalhost;
	}

	/** La dirección, si se puede seguir. */
	Optional<URI> allowed(String location) {
		URI target;
		try {
			target = new URI(location);
		} catch (URISyntaxException e) {
			return Optional.empty();
		}
		if (target.getHost() == null || target.getRawUserInfo() != null || !hosts.contains(normalized(target.getHost()))) {
			return Optional.empty();
		}
		boolean https = "https".equalsIgnoreCase(target.getScheme())
				&& (target.getPort() == -1 || target.getPort() == HTTPS_PORT);
		return https || (insecureLocalhost && isInsecureLocalhost(target)) ? Optional.of(target) : Optional.empty();
	}

	static boolean isInsecureLocalhost(URI url) {
		return "http".equalsIgnoreCase(url.getScheme()) && "localhost".equalsIgnoreCase(url.getHost());
	}

	static boolean isHostName(String host) {
		return host != null && host.strip().matches("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*");
	}

	private static String normalized(String host) {
		return host.strip().toLowerCase(Locale.ROOT);
	}
}
