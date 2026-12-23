package com.aulaquest.grader;

import static com.aulaquest.grader.worker.World.completed;
import static com.aulaquest.grader.worker.World.corridor;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.container.PaperDocker;
import com.aulaquest.grader.worker.Worker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Con la máquina a medias, el arranque igual borra lo que dejó el proceso anterior (decisión 363). */
@Timeout(30)
class BarridoAlArrancarTest {

	@TempDir
	Path dir;

	@Test
	void si_la_comprobacion_de_la_maquina_falla_igual_barre_antes() throws Exception {
		Map<String, String> values = Configs.valid();
		values.put("worker.id", "barrido-" + UUID.randomUUID());
		GraderConfig config = GraderConfig.load(Configs.write(dir, values), name -> Configs.TOKEN);
		List<String> requests = new CopyOnWriteArrayList<>();
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		PrintStream print = new PrintStream(output, true, StandardCharsets.UTF_8);

		// Una sola CPU contra el techo de 2 de la configuración.
		int code = GraderMain.serve(config, Optional.of(corridor(completed(""))),
				() -> PaperDocker.api("2", "2", 1, requests::add),
				new Worker.Timing(Duration.ofMillis(50), Duration.ofHours(1), Duration.ofSeconds(1)), print, print);

		assertThat(code).isEqualTo(1);
		assertThat(output.toString(StandardCharsets.UTF_8)).contains("menos CPU");
		assertThat(requests).anyMatch(line -> line.contains("/containers/json"));
	}
}
