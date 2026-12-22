package com.aulaquest.grader;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

import com.aulaquest.grader.config.Configs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GraderMainTest {

	@TempDir
	Path dir;

	private final ByteArrayOutputStream output = new ByteArrayOutputStream();

	private int run(Map<String, String> values) throws Exception {
		PrintStream print = new PrintStream(output, true, StandardCharsets.UTF_8);
		String file = Configs.write(dir, values).toString();
		return GraderMain.run(new String[] { file }, name -> Configs.TOKEN, print, print);
	}

	@Test
	void con_una_imagen_sin_digest_el_worker_no_arranca() throws Exception {
		Map<String, String> values = Configs.valid();
		values.put("profile.java21-junit.image", "registry.example/runner:latest");

		assertThat(run(values)).isEqualTo(1);
		assertThat(output.toString(StandardCharsets.UTF_8)).contains("no arranca", "profile.java21-junit.image");
	}

	@Test
	void con_una_configuracion_valida_arranca_sin_escribir_la_credencial() throws Exception {
		assertThat(run(Configs.valid())).isZero();
		assertThat(output.toString(StandardCharsets.UTF_8)).contains("oculta").doesNotContain(Configs.TOKEN);
	}
}
