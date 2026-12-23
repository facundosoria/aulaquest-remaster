package com.aulaquest.grader.container;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grader.job.Job;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Cuándo el worker saca las pruebas del proyecto montado, y cuánta salida guarda. */
@Timeout(30)
class PruebasOcultasTest {

	private static final String IMAGE = "alpine@sha256:" + "a".repeat(64);
	private static final FakeDocker.Answer RUNNING = answer(FakeDocker.state(true, 0, false));
	private static final FakeDocker.Answer EXITED = answer(FakeDocker.state(false, 0, false));

	@TempDir
	Path dir;

	private static FakeDocker.Answer answer(String body) {
		return new FakeDocker.Answer(200, body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private static FakeDocker.Answer said(int stream, String text) {
		return new FakeDocker.Answer(200, FakeDocker.frame(stream, text));
	}

	/** @return si el archivo estaba en cada mirada al contenedor */
	private List<Boolean> run(FakeDocker.Answer... logs) throws IOException, ContainerException {
		Path test = Files.writeString(dir.resolve("MainTest.java"), "class MainTest {}");
		FakeDocker fake = new FakeDocker();
		fake.on("inspect", RUNNING, RUNNING, RUNNING, EXITED);
		fake.on("logs", logs);
		List<Boolean> there = new ArrayList<>();
		fake.before("inspect", () -> there.add(Files.exists(test)));
		ContainerSpec spec = new ContainerSpec(UUID.randomUUID(), IMAGE, new Job.Limits(1, 32, 30, 256), List.of(),
				dir).hiding(List.of(test), 1024);

		new ContainerRunner(new DockerApi(() -> fake), System.err).run(spec);
		return there;
	}

	@Test
	void las_saca_recien_cuando_el_corredor_dice_que_compilo() throws Exception {
		assertThat(run(said(1, "\ngrader1 co"), said(1, "\ngrader1 compiled\n"))).containsExactly(true, true, false,
				false);
	}

	@Test
	void sin_esa_linea_en_la_salida_estandar_no_las_saca() throws Exception {
		assertThat(run(said(2, "\ngrader1 compiled\n"))).containsOnly(true);
	}

	@Test
	void guarda_de_la_salida_lo_que_pide_el_contenedor() throws Exception {
		FakeDocker fake = new FakeDocker();
		fake.on("logs", said(1, "a".repeat(200_000)));
		ContainerSpec spec = new ContainerSpec(UUID.randomUUID(), IMAGE, new Job.Limits(1, 32, 30, 256), List.of(), null)
				.hiding(List.of(), 100_000);

		ContainerRun run = new ContainerRunner(new DockerApi(() -> fake), System.err).run(spec);

		assertThat(run.stdout()).hasSize(100_000);
		assertThat(fake.steps()).filteredOn("logs"::equals).hasSize(1);
	}
}
