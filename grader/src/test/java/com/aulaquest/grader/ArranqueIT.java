package com.aulaquest.grader;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.container.DockerApi;
import com.aulaquest.grader.container.Orphans;
import com.aulaquest.grader.container.ProbeImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;

/** El arranque con un Docker de verdad, con la imagen de sondeo. */
@ResourceLock(ProbeImage.LOCK)
@Timeout(120)
@ExtendWith(ProbeImage.class)
class ArranqueIT {

	@TempDir
	Path dir;

	@Test
	void barre_lo_que_quedo_y_sin_corredor_sale_sin_pedir_trabajos() throws Exception {
		String worker = "it-" + UUID.randomUUID();
		Map<String, String> values = Configs.valid();
		values.put("monolith.url", "http://localhost:9");
		values.put("worker.id", worker);
		values.put("profile.java21-junit.image", Orphans.IMAGE);
		GraderConfig config = GraderConfig.load(Configs.write(dir, values), name -> Configs.TOKEN);
		DockerApi docker = DockerApi.connect(System::getenv);
		String orphan = Orphans.start(docker, worker);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		PrintStream print = new PrintStream(output, true, StandardCharsets.UTF_8);

		try {
			assertThat(GraderMain.serve(config, Optional.empty(), System::getenv, print, print)).isEqualTo(1);

			assertThat(output.toString(StandardCharsets.UTF_8)).contains("no pide trabajos", orphan);
			assertThat(Orphans.count(docker, worker)).isZero();
		} finally {
			Orphans.remove(docker, orphan);
		}
	}
}
