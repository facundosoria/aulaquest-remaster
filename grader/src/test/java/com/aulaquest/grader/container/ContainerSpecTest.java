package com.aulaquest.grader.container;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.aulaquest.grader.job.Job;

import tools.jackson.databind.json.JsonMapper;

class ContainerSpecTest {

	private static final String IMAGE = "registry.example/sonda@sha256:" + "a".repeat(64);
	private static final UUID JOB = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final Job.Limits LIMITS = new Job.Limits(1.5, 32, 10, 256);
	private final JsonMapper json = JsonMapper.builder().build();

	private static ContainerSpec spec(String image, Job.Limits limits, Path input) {
		return new ContainerSpec(JOB, image, limits, List.of("sh", "-c", "true"), input);
	}

	/** Entero: un campo de menos es un límite que no está, y uno de más es algo que se le da al alumno. */
	@Test
	void el_pedido_de_creacion_lleva_todos_los_limites_y_nada_mas() {
		// Se vuelve a leer: comparados como árboles, un long y un int del mismo valor no son iguales.
		assertThat(json.readTree(spec(IMAGE, LIMITS, null).body(json).toString())).isEqualTo(json.readTree("""
				{"Image":"%s","User":"1000:1000","Cmd":["sh","-c","true"],"Env":["SUITE_HEAP_MB=96"],
				 "Tty":false,"NetworkDisabled":true,
				 "Labels":{"com.aulaquest.grader":"runner","com.aulaquest.grader.job":"%s"},
				 "HostConfig":{"NetworkMode":"none","ReadonlyRootfs":true,"IpcMode":"none",
				  "Tmpfs":{"/work":"rw,noexec,nosuid,nodev,size=64m,mode=0700,uid=1000,gid=1000"},
				  "Memory":268435456,"MemorySwap":268435456,"MemorySwappiness":0,"NanoCpus":1500000000,
				  "PidsLimit":32,"CapDrop":["ALL"],"SecurityOpt":["no-new-privileges:true"],
				  "Privileged":false,"AutoRemove":false,"Init":true,"RestartPolicy":{"Name":"no"},
				  "Ulimits":[{"Name":"fsize","Soft":33554432,"Hard":33554432}],
				  "LogConfig":{"Type":"json-file","Config":{"max-size":"8m","max-file":"1"}}}}
				""".formatted(IMAGE, JOB)));
	}

	@Test
	void la_carpeta_del_proyecto_se_monta_de_solo_lectura_y_sin_ella_no_hay_montajes() {
		Path input = Path.of("proyecto").toAbsolutePath();

		assertThat(spec(IMAGE, LIMITS, input).body(json).path("HostConfig").path("Mounts"))
				.isEqualTo(json.createArrayNode().add(json.createObjectNode().put("Type", "bind")
						.put("Source", input.toString()).put("Target", "/input").put("ReadOnly", true)));
	}

	@Test
	void el_heap_de_la_suite_no_baja_de_16_mb() {
		assertThat(spec(IMAGE, new Job.Limits(1, 32, 10, 100), null).body(json).path("Env").get(0).asString())
				.isEqualTo("SUITE_HEAP_MB=16");
	}

	@Test
	void una_imagen_sin_digest_no_se_corre() {
		for (String image : List.of("alpine", "alpine:latest", "alpine@sha256:abc")) {
			assertThatIllegalArgumentException().as(image).isThrownBy(() -> spec(image, LIMITS, null));
		}
	}

	/** Para Docker un 0 es "sin límite". */
	@Test
	void sin_alguno_de_los_limites_no_hay_contenedor() {
		for (Job.Limits limits : List.of(new Job.Limits(0, 32, 10, 256), new Job.Limits(1e-12, 32, 10, 256),
				new Job.Limits(Double.NaN, 32, 10, 256), new Job.Limits(1025, 32, 10, 256),
				new Job.Limits(1, 0, 10, 256), new Job.Limits(1, -1, 10, 256), new Job.Limits(1, 1_048_577, 10, 256),
				new Job.Limits(1, 32, 0, 256), new Job.Limits(1, 32, 86_401, 256), new Job.Limits(1, 32, 10, 0),
				new Job.Limits(1, 32, 10, 65_537), new Job.Limits(1, 32, 10, 256, true))) {
			assertThatIllegalArgumentException().as(limits.toString()).isThrownBy(() -> spec(IMAGE, limits, null));
		}
	}
}
