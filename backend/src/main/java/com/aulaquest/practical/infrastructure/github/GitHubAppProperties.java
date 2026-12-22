package com.aulaquest.practical.infrastructure.github;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * La GitHub App de la instalación, tal como viene de la configuración ({@code plan.md}, "GitHub"). Acá no se valida
 * nada: un error al leer las propiedades hace que Spring escriba el valor de la última que leyó, que puede ser la
 * clave. Lo revisa {@link GitHubSettings}, con errores que solo nombran la propiedad.
 *
 * @param privateKey PEM, PKCS#1 o PKCS#8
 * @param privateKeyFile el archivo con la clave, en lugar de {@code privateKey}. Es un {@link GitSecret} por si
 *     alguien pone ahí la clave en vez de la ruta
 * @param clientSecretFile el archivo con el client secret, en lugar de {@code clientSecret}
 * @param downloadHosts a qué hosts se sigue la redirección de una descarga
 * @param timeout cuánto se espera cada respuesta, con el cuerpo entero
 * @param allowInsecureLocalhost si se acepta {@code http://localhost}: solo en {@code local} y en los tests
 */
@ConfigurationProperties("aulaquest.practical.github")
record GitHubAppProperties(
		String appId,
		String appSlug,
		String clientId,
		GitSecret privateKey,
		GitSecret privateKeyFile,
		GitSecret clientSecret,
		GitSecret clientSecretFile,
		@DefaultValue("https://api.github.com") String apiUrl,
		@DefaultValue("https://github.com") String webUrl,
		@DefaultValue("codeload.github.com") List<String> downloadHosts,
		@DefaultValue("PT10S") Duration timeout,
		@DefaultValue("false") boolean allowInsecureLocalhost) {
}
