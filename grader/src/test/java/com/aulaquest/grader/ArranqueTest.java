package com.aulaquest.grader;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(60)
class ArranqueTest {

	@TempDir
	Path dir;

	private final ByteArrayOutputStream output = new ByteArrayOutputStream();

	private int serve(Map<String, String> values) throws Exception {
		PrintStream print = new PrintStream(output, true, StandardCharsets.UTF_8);
		GraderConfig config = GraderConfig.load(Configs.write(dir, values), name -> Configs.TOKEN);
		return GraderMain.serve(config, Optional.empty(), name -> "unix:///no/existe.sock", print, print);
	}

	private String output() {
		return output.toString(StandardCharsets.UTF_8);
	}

	@Test
	void con_un_perfil_que_no_es_java_no_arranca() throws Exception {
		Map<String, String> values = Configs.valid();
		values.put("worker.id", "arranque-" + System.nanoTime());
		for (String key : new String[] { "image", "max-cpus", "max-pids", "max-memory-mb", "max-timeout-seconds" }) {
			values.put("profile.node22-vitest." + key, values.get("profile.java21-junit." + key));
		}

		assertThat(serve(values)).isEqualTo(1);
		assertThat(output()).contains("solo sabe correr java21-junit");
	}

	@Test
	void sin_docker_no_arranca() throws Exception {
		Map<String, String> values = Configs.valid();
		values.put("worker.id", "arranque-" + System.nanoTime());

		assertThat(serve(values)).isEqualTo(1);
		assertThat(output()).contains("El worker no arranca").doesNotContain(Configs.TOKEN);
	}

	@Test
	void run_entrega_la_configuracion_revisada_al_servicio() throws Exception {
		PrintStream print = new PrintStream(output, true, StandardCharsets.UTF_8);
		String file = Configs.write(dir, Configs.valid()).toString();

		int code = GraderMain.run(new String[] { file }, name -> Configs.TOKEN, print, print,
				config -> config.workerId().equals("grader-1") ? 7 : 8);

		assertThat(code).isEqualTo(7);
	}
}
