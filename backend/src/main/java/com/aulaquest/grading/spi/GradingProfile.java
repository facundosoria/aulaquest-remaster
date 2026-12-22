package com.aulaquest.grading.spi;

import java.util.Arrays;
import java.util.Optional;

/**
 * Los perfiles de ejecución, fijos en el código, con los límites del viejo
 * ({@code services/sandbox/api/src/main/resources/db/migration/}: {@code V21__create_grading_profile_catalog.sql:43-54},
 * {@code V45__seed_node22_vitest_profile.sql:14-19}, {@code V54__add_java21_spring_grading_profile.sql:15-20},
 * {@code V58__seed_dotnet10_mstest_profile.sql:14-19}) y sus mínimos ({@code V60__add_grading_profile_minimum_limits.sql:5-8}).
 * Un pedido puede elegir el tiempo y la memoria entre el mínimo y el máximo; sin elegir, va el de por defecto.
 *
 * <p>Qué imagen corre cada perfil lo decide el worker con su configuración, no el monolito.
 */
public enum GradingProfile {

	JAVA21_JUNIT("java21-junit", 2.0, 512, 5, 120, 120, 256, 1024, 1024),
	NODE22_VITEST("node22-vitest", 2.0, 256, 5, 60, 60, 256, 512, 1024),
	JAVA21_SPRING("java21-spring", 2.0, 512, 40, 60, 60, 320, 1024, 1024),
	DOTNET10_MSTEST("dotnet10-mstest", 1.0, 128, 20, 60, 60, 256, 512, 1024);

	private final String key;
	private final double cpus;
	private final int pids;
	private final int minTimeoutSeconds;
	private final int defaultTimeoutSeconds;
	private final int maxTimeoutSeconds;
	private final int minMemoryMb;
	private final int defaultMemoryMb;
	private final int maxMemoryMb;

	GradingProfile(String key, double cpus, int pids, int minTimeoutSeconds, int defaultTimeoutSeconds,
			int maxTimeoutSeconds, int minMemoryMb, int defaultMemoryMb, int maxMemoryMb) {
		this.key = key;
		this.cpus = cpus;
		this.pids = pids;
		this.minTimeoutSeconds = minTimeoutSeconds;
		this.defaultTimeoutSeconds = defaultTimeoutSeconds;
		this.maxTimeoutSeconds = maxTimeoutSeconds;
		this.minMemoryMb = minMemoryMb;
		this.defaultMemoryMb = defaultMemoryMb;
		this.maxMemoryMb = maxMemoryMb;
	}

	/** El perfil con esa clave ({@code java21-junit}); vacío si no hay ninguno. Distingue mayúsculas. */
	public static Optional<GradingProfile> byKey(String key) {
		return Arrays.stream(values()).filter(profile -> profile.key.equals(key)).findFirst();
	}

	/**
	 * Si se le ofrece al docente. Por ahora, solo Java: el worker no tiene cómo correr los demás, y un trabajo de
	 * un perfil que nadie corre queda en cola para siempre. Los otros siguen existiendo para lo ya guardado.
	 */
	public boolean isOffered() {
		return this == JAVA21_JUNIT;
	}

	public String key() {
		return key;
	}

	public double cpus() {
		return cpus;
	}

	public int pids() {
		return pids;
	}

	public int minTimeoutSeconds() {
		return minTimeoutSeconds;
	}

	public int defaultTimeoutSeconds() {
		return defaultTimeoutSeconds;
	}

	public int maxTimeoutSeconds() {
		return maxTimeoutSeconds;
	}

	public int minMemoryMb() {
		return minMemoryMb;
	}

	public int defaultMemoryMb() {
		return defaultMemoryMb;
	}

	public int maxMemoryMb() {
		return maxMemoryMb;
	}
}
