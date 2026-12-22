package com.aulaquest.practical.infrastructure.github;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import com.aulaquest.practical.domain.port.GitHost;
import com.aulaquest.practical.domain.port.GitHostException;
import com.aulaquest.practical.domain.port.GitHostException.Reason;
import com.aulaquest.testsupport.FakeGitHub;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La configuración de la App: vacía, Git apagado; a medias o sin https, la aplicación no arranca (criterio 6). */
class GitHubAppPropertiesTest {

	private static final String PREFIJO = "aulaquest.practical.github.";
	private static final String SECRETO = "cs_valorDePrueba";

	private static Map<String, String> completa() {
		Map<String, String> propiedades = new HashMap<>();
		propiedades.put("app-id", "12345");
		propiedades.put("app-slug", "aulaquest");
		propiedades.put("client-id", "Iv1.abc");
		propiedades.put("client-secret", SECRETO);
		propiedades.put("private-key", FakeGitHub.privateKeyPem());
		return propiedades;
	}

	private static GitHubSettings revisar(Map<String, String> propiedades) {
		Map<String, String> conPrefijo = new HashMap<>();
		propiedades.forEach((nombre, valor) -> conPrefijo.put(PREFIJO + nombre, valor));
		return GitHubSettings.of(GitHubDePrueba.leer(conPrefijo));
	}

	@Test
	void completa_configura_la_app_con_las_direcciones_de_github() {
		GitHubSettings settings = revisar(completa());

		assertThat(settings.app()).isPresent();
		assertThat(settings.apiUrl()).hasToString("https://api.github.com");
		assertThat(settings.webUrl()).hasToString("https://github.com");
		assertThat(settings.downloadHosts().allowed("https://codeload.github.com/x")).isPresent();
		assertThat(settings.timeout()).hasSeconds(10);
	}

	/** Como queda en {@code application.yml} sin ninguna variable: todas las propiedades, vacías. */
	@Test
	void vacia_deja_git_apagado() {
		Map<String, String> vacias = new HashMap<>();
		completa().keySet().forEach(nombre -> vacias.put(nombre, ""));
		vacias.put("private-key-file", "");
		vacias.put("client-secret-file", " ");
		GitHost host = new GitHubGitHost(revisar(vacias), Clock.systemUTC());

		assertThat(revisar(Map.of()).app()).isEmpty();
		assertThat(host.isConfigured()).isFalse();
		assertThatThrownBy(() -> host.installationUrl("s")).isInstanceOfSatisfying(GitHostException.class,
				e -> assertThat(e.reason()).isEqualTo(Reason.NOT_CONFIGURED));
		assertThatThrownBy(() -> host.repository(GitHubDePrueba.PLANTILLA)).isInstanceOfSatisfying(GitHostException.class,
				e -> assertThat(e.reason()).isEqualTo(Reason.NOT_CONFIGURED));
	}

	@ParameterizedTest
	@ValueSource(strings = {"app-id", "app-slug", "client-id", "client-secret", "private-key"})
	void a_medias_no_arranca_y_dice_que_falta(String falta) {
		Map<String, String> sinUna = completa();
		sinUna.put(falta, " ");
		assertThatThrownBy(() -> revisar(sinUna)).hasMessageContaining(PREFIJO + falta);

		Map<String, String> soloUna = Map.of(falta, completa().get(falta));
		assertThatThrownBy(() -> revisar(soloUna)).hasMessageContaining("a medias").hasMessageNotContaining(PREFIJO + falta);
	}

	@ParameterizedTest
	@CsvSource({
			"api-url, http://api.github.com",
			"api-url, http://localhost:8099",
			"web-url, http://github.com",
			"api-url, https://alguien:clave@api.github.com",
			"api-url, https://api.github.com?x=1",
			"api-url, https://api.github.com#x",
			"api-url, api.github.com",
			"api-url, https:///x",
			"api-url, 'https://api github.com'",
			"download-hosts, https://codeload.github.com",
			"download-hosts, *.github.com",
			"download-hosts, 'codeload.github.com,otro.test:8443'",
			"app-id, 12a",
			"app-id, 0",
			"app-slug, a/b",
			"client-id, 'a&b'",
			"timeout, 0s",
			"timeout, 61s",
			"private-key, no-es-una-clave",
	})
	void un_valor_que_no_sirve_no_arranca_y_se_nombra_la_propiedad_sin_el_valor(String nombre, String valor) {
		Map<String, String> propiedades = completa();
		propiedades.put(nombre, valor);

		assertThatThrownBy(() -> revisar(propiedades)).isInstanceOf(IllegalStateException.class).hasNoCause()
				.hasMessageContaining(PREFIJO + nombre).hasMessageNotContaining(valor);
	}

	/** También con Git apagado: una dirección mala no queda esperando a que alguien configure la App. */
	@Test
	void http_localhost_solo_donde_se_permite_y_ningun_otro_http() {
		assertThat(revisar(Map.of("api-url", "http://localhost:8099/", "allow-insecure-localhost", "true")).apiUrl())
				.hasToString("http://localhost:8099");
		assertThatThrownBy(() -> revisar(Map.of("api-url", "http://localhost:8099")));
		assertThatThrownBy(() -> revisar(Map.of("api-url", "http://localhost.otro.test", "allow-insecure-localhost", "true")));
	}

	@Test
	void la_clave_se_lee_en_pkcs1_y_en_pkcs8_y_es_la_misma() {
		GitHubApp pkcs8 = revisar(completa()).app().orElseThrow();
		Map<String, String> propiedades = completa();
		propiedades.put("private-key", FakeGitHub.privateKeyPkcs1Pem());
		GitHubApp pkcs1 = revisar(propiedades).app().orElseThrow();

		assertThat(pkcs1.jwt(GitHubDePrueba.AHORA).reveal()).isEqualTo(pkcs8.jwt(GitHubDePrueba.AHORA).reveal());
	}

	static Stream<String> claves_que_no_sirven() throws Exception {
		KeyPairGenerator corta = KeyPairGenerator.getInstance("RSA");
		corta.initialize(1024);
		KeyPairGenerator curva = KeyPairGenerator.getInstance("EC");
		String pem = FakeGitHub.privateKeyPem();
		return Stream.of(
				FakeGitHub.pem("PRIVATE KEY", corta.generateKeyPair().getPrivate().getEncoded()),
				FakeGitHub.pem("PRIVATE KEY", curva.generateKeyPair().getPrivate().getEncoded()),
				pem.substring(0, pem.length() / 2),
				pem.substring(0, 400) + pem.substring(500),
				pem.replace("PRIVATE KEY", "RSA PRIVATE KEY"),
				pem.replace("PRIVATE KEY", "PUBLIC KEY"));
	}

	@ParameterizedTest
	@MethodSource("claves_que_no_sirven")
	void una_clave_que_no_sirve_no_arranca_y_no_se_muestra(String clave) {
		Map<String, String> propiedades = completa();
		propiedades.put("private-key", clave);

		assertThatThrownBy(() -> revisar(propiedades)).hasNoCause()
				.hasMessageContaining(PREFIJO + "private-key").hasMessageNotContaining(clave.substring(30, 50));
	}

	@Test
	void los_secretos_pueden_venir_de_un_archivo_y_no_de_los_dos_lados(@TempDir Path carpeta) throws IOException {
		Map<String, String> propiedades = completa();
		propiedades.remove("private-key");
		propiedades.remove("client-secret");
		propiedades.put("private-key-file", Files.writeString(carpeta.resolve("clave.pem"), FakeGitHub.privateKeyPem()).toString());
		propiedades.put("client-secret-file", Files.writeString(carpeta.resolve("secreto"), SECRETO + "\n").toString());

		assertThat(revisar(propiedades).app().orElseThrow().clientSecret().reveal()).isEqualTo(SECRETO);

		propiedades.put("client-secret", SECRETO);
		assertThatThrownBy(() -> revisar(propiedades)).hasMessageContaining("dos veces").hasMessageNotContaining(SECRETO);
	}

	/** Lo más fácil de equivocar: pegar la clave en la variable del archivo. */
	@Test
	void un_archivo_que_no_se_puede_leer_no_arranca_y_no_muestra_lo_que_habia_en_la_propiedad(@TempDir Path carpeta)
			throws IOException {
		Path grande = Files.write(carpeta.resolve("grande"), new byte[16 * 1024 + 1]);
		Path vacio = Files.createFile(carpeta.resolve("vacio"));
		for (String ruta : new String[] {FakeGitHub.privateKeyPem(), "no-esta.pem", grande.toString(), vacio.toString()}) {
			Map<String, String> propiedades = completa();
			propiedades.remove("private-key");
			propiedades.put("private-key-file", ruta);

			assertThatThrownBy(() -> revisar(propiedades)).hasNoCause()
					.hasMessageContaining(PREFIJO + "private-key-file").hasMessageNotContaining(ruta);
		}
	}

	@Test
	void las_propiedades_no_muestran_los_secretos() {
		Map<String, String> conPrefijo = new HashMap<>();
		completa().forEach((nombre, valor) -> conPrefijo.put(PREFIJO + nombre, valor));
		GitHubAppProperties propiedades = GitHubDePrueba.leer(conPrefijo);
		String todo = propiedades + JsonMapper.shared().writeValueAsString(propiedades) + GitHubSettings.of(propiedades);

		assertThat(todo).contains("Iv1.abc", "[oculto]").doesNotContain(SECRETO, "BEGIN");
	}

	/**
	 * Arrancando con Spring: el error que imprime sale de la excepción y de la última propiedad que leyó, y ninguna de
	 * las dos puede tener un secreto.
	 */
	@Test
	void la_aplicacion_no_arranca_a_medias_y_el_error_no_muestra_nada() {
		Map<String, String> propiedades = completa();
		propiedades.remove("app-id");
		String[] pares = propiedades.entrySet().stream().map(par -> PREFIJO + par.getKey() + "=" + par.getValue())
				.toArray(String[]::new);

		new ApplicationContextRunner().withBean(Clock.class, Clock::systemUTC)
				.withUserConfiguration(PracticalGitHubConfig.class).withPropertyValues(pares).run(contexto -> {
					StringWriter error = new StringWriter();
					contexto.getStartupFailure().printStackTrace(new PrintWriter(error, true));
					assertThat(error.toString()).contains("a medias", PREFIJO + "app-id")
							.doesNotContain(SECRETO, "BEGIN", "BindException");
				});
	}
}
