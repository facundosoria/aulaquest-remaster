package com.aulaquest.courses.domain.rules;

import java.util.List;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LinkRulesTest {

	@Test
	void acepta_http_y_https_con_servidor_tal_como_vinieron() {
		for (String url : List.of("https://ejemplo.test", "HTTP://ejemplo.test:8080/a/b?c=d&e=%20#f",
				"https://github.com/catedra/repo", "https://es.wikipedia.test/wiki/Programación", "http://[::1]/x")) {
			assertThat(LinkRules.url(url)).isEqualTo(url);
		}
	}

	@Test
	void el_largo_maximo_es_2048() {
		String url = "https://ejemplo.test/" + "a".repeat(2_048 - "https://ejemplo.test/".length());
		assertThat(LinkRules.url(url)).hasSize(2_048);
		assertThatThrownBy(() -> LinkRules.url(url + "a")).isInstanceOf(ProblemException.class);
	}

	@Test
	void rechaza_todo_lo_demas() {
		for (String url : List.of("javascript:alert(1)", "javascript://ejemplo.test/%0Aalert(1)", "data:text/html,x",
				"file:///etc/passwd", "file://ejemplo.test/x", "ftp://ejemplo.test", "//ejemplo.test", "/ruta",
				"ejemplo.test", "https:ejemplo.test", "https://", "https:///ruta", "https://ana@ejemplo.test",
				"https://ana:clave@ejemplo.test", "https://@ejemplo.test", "https://a@b@ejemplo.test",
				" https://ejemplo.test", "https://ejemplo.test ", "https://ejemplo.test/a b",
				"https://ejemplo.test/\n", "https://ejemplo.test/\t", "https://ejemplo.test/\u00a0",
				"https://ejemplo.test/\u202e", "https://ejemplo.test/\u200b", "https://ejemplo.test\\@otro.test", "")) {
			assertThatThrownBy(() -> LinkRules.url(url)).as(url).isInstanceOf(ProblemException.class);
		}
		assertThatThrownBy(() -> LinkRules.url(null)).isInstanceOf(ProblemException.class);
	}
}
