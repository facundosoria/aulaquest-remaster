package com.aulaquest.grader.runner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * Lo de {@link Sandbox} que se puede probar fuera de un contenedor. <b>Ningún test llama a {@code run}</b>: mata todos
 * los procesos que ve, que acá serían los de la máquina.
 */
@Timeout(30)
class SandboxTest {

	@TempDir
	Path dir;

	@Test
	void esta_maquina_no_es_el_contenedor_del_corredor() {
		assertThat(Sandbox.isContainer()).isFalse();
	}

	@Test
	void los_procesos_no_heredan_ninguna_variable_de_entorno() {
		assertThat(Sandbox.builder(List.of("nada"), dir).environment()).isEmpty();
	}

	@Test
	void no_sigue_hasta_que_desaparecen_todas_las_pruebas() throws Exception {
		Path first = Files.createFile(dir.resolve("ATest.java"));
		Path second = Files.createFile(dir.resolve("BTest.java"));
		CompletableFuture<Void> waiting = CompletableFuture.runAsync(() -> {
			try {
				new Sandbox().awaitRemoval(List.of(first, second));
			} catch (IOException | InterruptedException e) {
				throw new IllegalStateException(e);
			}
		});

		Files.delete(first);
		Thread.sleep(300);
		assertThat(waiting).isNotDone();

		Files.delete(second);
		waiting.get(10, TimeUnit.SECONDS);
	}

	@Test
	void si_las_pruebas_no_desaparecen_sale_con_error() throws Exception {
		Path test = Files.createFile(dir.resolve("ATest.java"));

		assertThatIOException()
				.isThrownBy(() -> new Sandbox(Duration.ofMillis(200)).awaitRemoval(List.of(test)));
	}
}
