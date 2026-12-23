package com.aulaquest.grader.container;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;

import tools.jackson.databind.JsonNode;

/**
 * El barrido y la comprobación con un Docker de verdad, con la imagen de {@code TrabajosHostilesIT}.
 */
@ResourceLock(ProbeImage.LOCK)
@Timeout(120)
@ExtendWith(ProbeImage.class)
class BarridoIT {

	private final String mine = "it-" + UUID.randomUUID();
	private final String theirs = "it-" + UUID.randomUUID();
	private final List<String> created = new ArrayList<>();
	private DockerApi docker;

	private void orphan(String owner) throws ContainerException {
		created.add(Orphans.start(docker, owner));
	}

	private int running(String owner) throws ContainerException {
		int count = 0;
		for (JsonNode container : docker.containers(ContainerRunner.OWNER_LABEL, owner)) {
			count += container.path("State").asString("").equals("running") ? 1 : 0;
		}
		return count;
	}

	@AfterEach
	void remove() throws ContainerException {
		for (String name : created) {
			docker.remove(name);
		}
	}

	@Test
	void borra_el_propio_que_sigue_corriendo_y_deja_el_ajeno() throws Exception {
		docker = DockerApi.connect(System::getenv);
		docker.verify(List.of(Orphans.IMAGE));
		orphan(mine);
		orphan(theirs);
		assertThat(running(mine)).isEqualTo(1);

		new ContainerRunner(docker, mine, System.err).sweep();

		assertThat(docker.containers(ContainerRunner.OWNER_LABEL, mine).isEmpty()).isTrue();
		assertThat(running(theirs)).isEqualTo(1);
	}

	@Test
	void sin_la_imagen_no_sirve() throws Exception {
		docker = DockerApi.connect(System::getenv);
		assertThatExceptionOfType(ContainerException.class)
				.isThrownBy(() -> docker.verify(List.of("alpine@sha256:" + "0".repeat(64))))
				.withMessageContaining("404");
	}
}
