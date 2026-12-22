package com.aulaquest.practical.infrastructure.github;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import com.aulaquest.practical.domain.port.GitRepository;
import com.aulaquest.testsupport.FakeGitHub;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** El adaptador de verdad contra {@link FakeGitHub}, con la hora fija y sin Spring. */
final class GitHubDePrueba implements AutoCloseable {

	static final long INSTALACION = 77;
	static final GitRepository PLANTILLA = new GitRepository(INSTALACION, "escuela", "plantilla");
	static final GitRepository ALUMNO = new GitRepository(INSTALACION, "escuela", "aq-1");
	static final Instant AHORA = Instant.parse("2026-12-21T15:00:00Z");

	final Reloj reloj = new Reloj();
	final FakeGitHub gitHub = new FakeGitHub(reloj);
	final GitHubGitHost host;

	GitHubDePrueba() {
		this(Map.of());
	}

	GitHubDePrueba(Map<String, String> ajustes) {
		gitHub.installation(INSTALACION, "escuela", "Organization");
		Map<String, String> propiedades = new HashMap<>(gitHub.properties());
		ajustes.forEach((nombre, valor) -> propiedades.put("aulaquest.practical.github." + nombre, valor));
		host = new GitHubGitHost(GitHubSettings.of(leer(propiedades)), reloj);
	}

	/** Con una plantilla de un archivo en {@code main} y otro en {@code tests}. */
	GitHubDePrueba conPlantilla() {
		gitHub.repository("escuela/plantilla", "private", true);
		gitHub.commit("escuela/plantilla", "main", Map.of("src/Main.java", "class Main {}"));
		gitHub.commit("escuela/plantilla", "tests", Map.of("MainTest.java", "class MainTest {}"));
		return this;
	}

	String punta(String rama) {
		return gitHub.head("escuela/plantilla", rama).sha();
	}

	static GitHubAppProperties leer(Map<String, String> propiedades) {
		return new Binder(new MapConfigurationPropertySource(propiedades))
				.bindOrCreate("aulaquest.practical.github", GitHubAppProperties.class);
	}

	@Override
	public void close() {
		gitHub.close();
	}

	static final class Reloj extends Clock {

		private volatile Instant ahora = AHORA;

		void pasan(Duration tiempo) {
			ahora = ahora.plus(tiempo);
		}

		@Override
		public Instant instant() {
			return ahora;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}
	}
}
