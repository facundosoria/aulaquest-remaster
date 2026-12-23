package com.aulaquest.grader.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import com.aulaquest.grader.config.Configs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** En claro se habla solo con esta máquina: aunque el sistema tenga un proxy, la credencial no sale por él. */
class SinProxyTest {

	@TempDir
	Path dir;

	@Test
	void http_a_la_propia_maquina_no_pasa_por_el_proxy() throws Exception {
		Map<String, String> before = new HashMap<>();
		Map<String, String> proxy = Map.of("http.proxyHost", "192.0.2.1", "http.proxyPort", "9",
				"http.nonProxyHosts", "");
		proxy.forEach((key, value) -> before.put(key, System.setProperty(key, value)));
		try (FakeMonolith monolith = new FakeMonolith();
				MonolithClient client = new MonolithClient(Configs.against(dir, monolith.url()),
						MonolithClient.Policy.DEFAULT)) {
			monolith.reply(204, "");

			assertThat(client.claim()).isEmpty();
		} finally {
			before.forEach((key, value) -> {
				if (value == null) {
					System.clearProperty(key);
				} else {
					System.setProperty(key, value);
				}
			});
		}
	}
}
