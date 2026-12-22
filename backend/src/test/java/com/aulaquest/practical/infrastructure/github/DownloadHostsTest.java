package com.aulaquest.practical.infrastructure.github;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** A dónde se sigue una descarga: la lista de lo permitido (criterio 29). */
class DownloadHostsTest {

	private static final DownloadHosts HOSTS = new DownloadHosts(List.of("codeload.github.com"), false);

	@ParameterizedTest
	@ValueSource(strings = {
			"https://codeload.github.com/escuela/x/legacy.tar.gz/abc?token=t",
			"https://codeload.github.com:443/x",
			"HTTPS://Codeload.GitHub.com/x",
	})
	void un_host_de_la_lista_por_https(String location) {
		assertThat(HOSTS.allowed(location)).hasValueSatisfying(url -> assertThat(url).hasToString(location));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"http://codeload.github.com/x",
			"https://codeload.github.com:8443/x",
			"https://codeload.github.com:80/x",
			"https://otro.test/x",
			"https://otro.test/codeload.github.com",
			"https://otro.test/?https://codeload.github.com/",
			"https://otro.test#codeload.github.com",
			"https://codeload.github.com.otro.test/x",
			"https://otrocodeload.github.com/x",
			"https://github.com/x",
			"https://sub.codeload.github.com/x",
			"https://codeload.github.com./x",
			"https://codeload.github.com@otro.test/x",
			"https://codeload.github.com:clave@otro.test/x",
			"https://alguien@codeload.github.com/x",
			"https://otro.test\\@codeload.github.com/x",
			"https://codeload.github.com\\.otro.test/x",
			"https://codeload.github.com%2eotro.test/x",
			"https://codeload.github.com otro.test/x",
			"https://codeloаd.github.com/x",
			"https://127.0.0.1/x",
			"https://[::1]/x",
			"https:///x",
			"https:codeload.github.com/x",
			"//codeload.github.com/x",
			"/x",
			"",
			"ftp://codeload.github.com/x",
			"file:///etc/passwd",
			"http://localhost/x",
	})
	void todo_lo_demas_no(String location) {
		assertThat(HOSTS.allowed(location)).isEmpty();
	}

	@Test
	void localhost_sin_https_solo_donde_se_permite_y_estando_en_la_lista() {
		assertThat(new DownloadHosts(List.of("localhost"), true).allowed("http://localhost:8099/x")).isPresent();
		assertThat(new DownloadHosts(List.of("localhost"), false).allowed("http://localhost:8099/x")).isEmpty();
		assertThat(new DownloadHosts(List.of("codeload.github.com"), true).allowed("http://localhost:8099/x")).isEmpty();
		assertThat(new DownloadHosts(List.of("codeload.github.com"), true).allowed("http://codeload.github.com/x")).isEmpty();
	}
}
