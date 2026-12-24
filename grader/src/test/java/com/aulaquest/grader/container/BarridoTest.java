package com.aulaquest.grader.container;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grader.job.Job;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** El barrido y la comprobación de la máquina contra un demonio de mentira; con Docker, {@code BarridoIT}. */
@Timeout(20)
class BarridoTest {

	private static final String IMAGE = "registry.example/sonda@sha256:" + "a".repeat(64);
	private static final String INFO = "{\"OSType\":\"linux\",\"CgroupVersion\":\"2\",\"MemoryLimit\":true,"
			+ "\"SwapLimit\":true,\"PidsLimit\":true,\"CpuCfsQuota\":true}";

	private final FakeDocker docker = new FakeDocker();
	private final ContainerRunner runner = new ContainerRunner(new DockerApi(() -> docker), "uno", System.err);

	private static String container(String id, String name, String owner) {
		return "{\"Id\":\"" + id + "\",\"Names\":[\"/" + name + "\"],\"State\":\"running\",\"Labels\":{\""
				+ ContainerRunner.OWNER_LABEL + "\":\"" + owner + "\"}}";
	}

	private List<String> removed() {
		return docker.requests.stream().filter(line -> line.startsWith("DELETE ")).toList();
	}

	@Test
	void borra_los_propios_tambien_corriendo_y_ninguno_ajeno() throws Exception {
		// El demonio de mentira llama "inspect" a todo lo que termina en /json, también a la lista.
		docker.on("inspect", 200, "[" + container("aaa", "grader-1", "uno") + "," + container("bbb", "grader-2", "dos")
				+ ",{\"Id\":\"ccc\",\"Names\":[\"/otro\"]}]");

		runner.sweep();

		assertThat(removed()).containsExactly("DELETE /v1.44/containers/aaa?force=1&v=1");
		assertThat(URLDecoder.decode(docker.requests.getFirst(), StandardCharsets.UTF_8))
				.contains("all=1", "{\"label\":[\"com.aulaquest.grader.worker=uno\"]}");
	}

	@Test
	void no_toca_el_contenedor_de_una_corrida_en_curso_que_lleva_su_dueno() throws Exception {
		docker.before("logs", () -> {
			String name = docker.requests.getFirst().replaceFirst(".*name=", "");
			docker.on("inspect", 200, "[" + container("vivo", name, "uno") + "]");
			try {
				runner.sweep();
			} catch (ContainerException e) {
				throw new AssertionError(e);
			}
		});

		runner.run(new ContainerSpec(UUID.randomUUID(), IMAGE, new Job.Limits(1, 32, 1, 256), List.of(), null));

		assertThat(docker.created).contains("\"com.aulaquest.grader.worker\":\"uno\"");
		assertThat(removed()).as("solo el borrado del final de la corrida").hasSize(1);
	}

	/** La corrida se marca en curso antes de crearlo: entre el alta y el arranque ya está en la lista de Docker. */
	@Test
	void no_toca_un_contenedor_que_se_esta_creando_o_arrancando() throws Exception {
		for (String step : List.of("create", "start")) {
			docker.requests.clear();
			docker.before(step, () -> {
				String name = docker.requests.stream().filter(line -> line.contains("name=")).findFirst().orElseThrow()
						.replaceFirst(".*name=", "");
				docker.on("inspect", 200, "[" + container("nuevo", name, "uno") + "]");
				try {
					runner.sweep();
				} catch (ContainerException e) {
					throw new AssertionError(e);
				}
				docker.on("inspect", 200, FakeDocker.state(false, 0, false));
			});

			runner.run(new ContainerSpec(UUID.randomUUID(), IMAGE, new Job.Limits(1, 32, 1, 256), List.of(), null));

			assertThat(removed()).as("durante " + step + " solo el borrado del final").hasSize(1);
			docker.before(step, () -> {
			});
		}
	}

	@Test
	void un_contenedor_que_no_se_puede_borrar_no_frena_a_los_demas() throws Exception {
		docker.on("inspect", 200, "[" + container("aaa", "grader-1", "uno") + "," + container("bbb", "grader-2", "uno")
				+ "]");
		docker.on("remove", new FakeDocker.Answer(500, new byte[0]), new FakeDocker.Answer(204, new byte[0]));

		runner.sweep();

		assertThat(removed()).containsExactly("DELETE /v1.44/containers/aaa?force=1&v=1",
				"DELETE /v1.44/containers/bbb?force=1&v=1");
	}

	@Test
	void con_menos_cpu_que_el_techo_del_worker_no_sirve() throws Exception {
		DockerApi api = new DockerApi(() -> docker);
		docker.on("info", 200, INFO.replace("}", ",\"NCPU\":2}"));

		api.verify(List.of(IMAGE), 2);
		assertThatExceptionOfType(ContainerException.class).isThrownBy(() -> api.verify(List.of(IMAGE), 2.5))
				.withMessageContaining("CPU");
	}

	@Test
	void sin_dueno_no_barre() {
		ContainerRunner nobody = new ContainerRunner(new DockerApi(() -> docker), System.err);

		assertThatExceptionOfType(IllegalStateException.class).isThrownBy(nobody::sweep);
		assertThat(docker.requests).isEmpty();
	}

	@Test
	void con_cgroup_v2_los_limites_y_la_imagen_la_maquina_sirve() throws Exception {
		docker.on("info", 200, INFO);

		new DockerApi(() -> docker).verify(List.of(IMAGE));

		assertThat(docker.requests).containsExactly("GET /v1.44/info", "GET /v1.44/images/" + IMAGE + "/json");
	}

	@Test
	void sin_cgroup_v2_sin_un_limite_o_sin_la_imagen_no_sirve() {
		DockerApi api = new DockerApi(() -> docker);
		for (String broken : List.of(INFO.replace("\"2\"", "\"1\""), INFO.replace("linux", "windows"),
				INFO.replace("\"MemoryLimit\":true", "\"MemoryLimit\":false"),
				INFO.replace("\"SwapLimit\":true", "\"SwapLimit\":false"),
				INFO.replace("\"PidsLimit\":true", "\"PidsLimit\":false"),
				INFO.replace(",\"CpuCfsQuota\":true", ""))) {
			docker.on("info", 200, broken);
			assertThatExceptionOfType(ContainerException.class).as(broken).isThrownBy(() -> api.verify(List.of(IMAGE)));
		}
		docker.on("info", 200, INFO);
		docker.on("inspect", 404, "");
		assertThatExceptionOfType(ContainerException.class).isThrownBy(() -> api.verify(List.of(IMAGE)))
				.withMessageContaining(IMAGE);
	}

	@Test
	void con_otro_almacen_de_imagenes_no_sirve() throws Exception {
		DockerApi api = new DockerApi(() -> docker);
		for (String status : List.of("[[\"Backing Filesystem\",\"extfs\"]]", "[]", "null")) {
			docker.on("info", 200, INFO.replace("}", ",\"DriverStatus\":" + status + "}"));
			assertThatExceptionOfType(ContainerException.class).as(status).isThrownBy(() -> api.verify(List.of(IMAGE)))
					.withMessageContaining("containerd");
		}
		docker.on("info", 200,
				INFO.replace("}", ",\"DriverStatus\":[[\"driver-type\",\"io.containerd.snapshotter.v1\"]]}"));
		api.verify(List.of(IMAGE));
	}
}
