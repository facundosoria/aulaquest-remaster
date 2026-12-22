package com.aulaquest.grader.job;

import java.util.Optional;

import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.config.Profile;
import com.aulaquest.grader.config.ProfileSettings;

/**
 * Revisa un trabajo contra el techo propio antes de bajar o correr nada (criterio 29). Cada límite tiene que estar
 * entre lo mínimo y el techo: para Docker, un 0 en memoria, CPU o procesos es "sin límite".
 */
public final class Ceiling {

	private Ceiling() {
	}

	/** El motivo del {@code REJECTED}, con la forma que acepta el monolito; vacío si el trabajo se puede correr. */
	public static Optional<String> rejection(Job job, GraderConfig config) {
		ProfileSettings settings = Profile.byKey(job.profile()).map(config.profiles()::get).orElse(null);
		if (settings == null) {
			return Optional.of("PROFILE_NOT_CONFIGURED");
		}
		Job.Limits limits = job.limits();
		if (limits.unknown()) {
			return Optional.of("LIMIT_NOT_SUPPORTED");
		}
		if (!(limits.cpus() > 0 && limits.cpus() <= settings.maxCpus())) {
			return Optional.of("CPU_OUT_OF_RANGE");
		}
		if (limits.pids() < 1 || limits.pids() > settings.maxPids()) {
			return Optional.of("PIDS_OUT_OF_RANGE");
		}
		if (limits.memoryMb() < 1 || limits.memoryMb() > settings.maxMemoryMb()) {
			return Optional.of("MEMORY_OUT_OF_RANGE");
		}
		if (limits.timeoutSeconds() < 1 || limits.timeoutSeconds() > settings.maxTimeoutSeconds()) {
			return Optional.of("TIMEOUT_OUT_OF_RANGE");
		}
		return Optional.empty();
	}
}
