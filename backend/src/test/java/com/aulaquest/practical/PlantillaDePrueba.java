package com.aulaquest.practical;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.aulaquest.grading.Cola;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.GitConnections;
import com.aulaquest.practical.domain.rules.ContentRules;
import com.aulaquest.practical.domain.rules.ContentRules.ContentInput;
import com.aulaquest.practical.domain.rules.ContentRules.SuiteInput;
import com.aulaquest.testsupport.FakeGitHub;
import com.aulaquest.testsupport.TestOrganizations;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Una organización con GitHub conectado y sus desafíos con contenido verificado, sembrados como los dejará
 * {@code practical/T6}: la plantilla existe en el {@link FakeGitHub} con {@code main} y {@code tests}.
 */
final class PlantillaDePrueba {

	private static final AtomicLong INSTALACIONES = new AtomicLong(7_000_000);
	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");

	record Desafio(UUID id, String repositorio, String main, String tests) {
	}

	private final FakeGitHub gitHub;
	private final Contents contents;
	final UUID organizacion;
	private final String cuenta;

	PlantillaDePrueba(TestOrganizations organizations, FakeGitHub gitHub, GitConnections connections,
			Contents contents) {
		this.gitHub = gitHub;
		this.contents = contents;
		this.organizacion = organizations.create().id();
		long instalacion = INSTALACIONES.incrementAndGet();
		this.cuenta = "escuela-" + instalacion;
		gitHub.installation(instalacion, cuenta, "Organization");
		en(() -> connections.saveAndFlush(new GitConnection(FakeGitHub.accountId(cuenta), cuenta, instalacion,
				UUID.randomUUID(), AHORA)));
	}

	/**
	 * La cola y las pruebas en curso, de todas las organizaciones, quedan cerradas: el barrido recorre todas, y lo que
	 * dejó otro test encolaría trabajos en medio de este.
	 */
	static void limpiar(JdbcTemplate jdbc) {
		Cola.vaciar(jdbc);
		jdbc.update("UPDATE practical_reference_run SET status = 'SUPERSEDED', finished_at = now(), next_job_at = NULL"
				+ " WHERE status = 'QUEUED'");
	}

	void en(Runnable trabajo) {
		TenantScope.run(organizacion, trabajo);
	}

	Desafio verificado() {
		UUID desafio = UUID.randomUUID();
		// Corto: el tar del GitHub de mentira corta los nombres a 100.
		String nombre = "p-" + desafio.toString().substring(0, 8);
		String completo = cuenta + "/" + nombre;
		gitHub.repository(completo, "private", true);
		String main = gitHub.commit(completo, "main", Map.of("src/main/java/Main.java", "class Main {}"));
		String tests = gitHub.commit(completo, "tests",
				Map.of("tests/reference/src/main/java/Main.java", "class Main { /* solución */ }"));
		en(() -> {
			PracticalContent content = new PracticalContent(desafio, ContentRules.check(new ContentInput(completo,
					"java21-junit", null, null, List.of(new SuiteInput("basicos", List.of("MainTest"), 10, 100))),
					cuenta), UUID.randomUUID(), AHORA);
			content.verify(main, tests, AHORA);
			contents.saveAndFlush(content);
		});
		return new Desafio(desafio, completo, main, tests);
	}

	/** Vuelve a verificar con otro commit de {@code main}: es otra versión del contenido. */
	Desafio verificarOtra(Desafio desafio) {
		String main = gitHub.commit(desafio.repositorio(), "main",
				Map.of("src/main/java/Main.java", "class Main { int " + INSTALACIONES.incrementAndGet() + "; }"));
		en(() -> {
			PracticalContent content = contents.findByChallengeId(desafio.id()).orElseThrow();
			content.verify(main, desafio.tests(), AHORA);
			contents.saveAndFlush(content);
		});
		return new Desafio(desafio.id(), desafio.repositorio(), main, desafio.tests());
	}

	void publicar(Desafio desafio) {
		en(() -> {
			PracticalContent content = contents.findByChallengeId(desafio.id()).orElseThrow();
			content.freeze(AHORA);
			contents.saveAndFlush(content);
		});
	}
}
