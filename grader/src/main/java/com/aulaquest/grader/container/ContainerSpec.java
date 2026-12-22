package com.aulaquest.grader.container;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.job.Job;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Un contenedor a correr, y el pedido de creación que sale de él. Los límites son los del sistema viejo, copiados de
 * {@code services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/RunnerSpec.java:86-150} y
 * {@code :186-198}. No hay forma de pedir uno sin alguno: para Docker un 0 es "sin límite", así que se rechaza acá
 * ({@code RunnerLimits.java:29-44}).
 *
 * @param image   solo por digest
 * @param command lo que va después del {@code ENTRYPOINT} de la imagen
 * @param input   la carpeta del proyecto, que se monta de solo lectura en {@code /input}; nula si no hay
 */
public record ContainerSpec(UUID jobId, String image, Job.Limits limits, List<String> command, Path input) {

	/** La llevan todos los contenedores del worker: por ella se los reconoce. */
	public static final String LABEL = "com.aulaquest.grader";
	public static final String JOB_LABEL = "com.aulaquest.grader.job";

	static final long FILE_BYTES = 32L * 1024 * 1024;
	private static final long BYTES_PER_MB = 1024L * 1024;
	private static final double NANOS_PER_CPU = 1_000_000_000d;
	/** Memoria que no va al heap de la suite: la JVM del corredor y la nativa. */
	private static final long RUNNER_RESERVE_MB = 160;
	private static final long MIN_SUITE_HEAP_MB = 16;
	private static final String WORK_TMPFS = "rw,noexec,nosuid,nodev,size=64m,mode=0700,uid=1000,gid=1000";

	public ContainerSpec {
		command = List.copyOf(command);
		if (!GraderConfig.isPinned(image)) {
			throw new IllegalArgumentException("La imagen no está fijada por digest.");
		}
		if (!(limits.cpus() > 0 && limits.cpus() <= 1024) || Math.round(limits.cpus() * NANOS_PER_CPU) < 1
				|| limits.memoryMb() < 1 || limits.memoryMb() > 65_536 || limits.pids() < 1
				|| limits.pids() > 1_048_576 || limits.timeoutSeconds() < 1 || limits.timeoutSeconds() > 86_400
				|| limits.unknown()) {
			throw new IllegalArgumentException("Hay un límite que falta o no se puede cumplir.");
		}
	}

	/** El cuerpo de {@code POST /containers/create}. El entorno del worker no entra. */
	ObjectNode body(JsonMapper json) {
		ObjectNode body = json.createObjectNode();
		body.put("Image", image);
		body.put("User", "1000:1000");
		if (!command.isEmpty()) {
			command.forEach(body.putArray("Cmd")::add);
		}
		long heap = Math.max(MIN_SUITE_HEAP_MB, limits.memoryMb() - RUNNER_RESERVE_MB);
		body.putArray("Env").add("SUITE_HEAP_MB=" + heap);
		body.put("Tty", false);
		body.put("NetworkDisabled", true);
		body.putObject("Labels").put(LABEL, "runner").put(JOB_LABEL, jobId.toString());

		ObjectNode host = body.putObject("HostConfig");
		host.put("NetworkMode", "none");
		host.put("ReadonlyRootfs", true);
		// Sin /dev/shm, que se podría escribir fuera de /work.
		host.put("IpcMode", "none");
		host.putObject("Tmpfs").put("/work", WORK_TMPFS);
		long memory = limits.memoryMb() * BYTES_PER_MB;
		host.put("Memory", memory);
		host.put("MemorySwap", memory);
		host.put("MemorySwappiness", 0);
		host.put("NanoCpus", Math.round(limits.cpus() * NANOS_PER_CPU));
		host.put("PidsLimit", limits.pids());
		host.putArray("CapDrop").add("ALL");
		host.putArray("SecurityOpt").add("no-new-privileges:true");
		host.put("Privileged", false);
		host.put("AutoRemove", false);
		host.put("Init", true);
		host.putObject("RestartPolicy").put("Name", "no");
		host.putArray("Ulimits").addObject().put("Name", "fsize").put("Soft", FILE_BYTES).put("Hard", FILE_BYTES);
		host.putObject("LogConfig").put("Type", "json-file").putObject("Config")
				.put("max-size", "8m").put("max-file", "1");
		if (input != null) {
			// Mounts y no Binds: Binds separa con ":" y crea la carpeta si falta.
			host.putArray("Mounts").addObject().put("Type", "bind")
					.put("Source", input.toAbsolutePath().normalize().toString())
					.put("Target", "/input").put("ReadOnly", true);
		}
		return body;
	}
}
