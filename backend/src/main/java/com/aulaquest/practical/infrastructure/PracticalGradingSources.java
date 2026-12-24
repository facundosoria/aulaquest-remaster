package com.aulaquest.practical.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

import com.aulaquest.grading.spi.GradingSources;
import com.aulaquest.practical.application.ReferenceRunService;
import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.GitConnections;
import com.aulaquest.practical.domain.port.GitHost;
import com.aulaquest.practical.domain.port.GitRepository;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.practical.domain.rules.SourceRef;
import org.springframework.stereotype.Component;

/**
 * El código y las pruebas que {@code practical} le da al worker ({@code practical/plan.md}, "Entre módulos"). Por ahora
 * los de la prueba de la solución: la plantilla en {@code main} y en la rama de pruebas, de los commits para los que se
 * pidió. Corre sin transacción y en la organización del trabajo: la prueba de otra no existe. Devuelve el tar ya
 * descomprimido.
 */
@Component
class PracticalGradingSources implements GradingSources {

	private final ReferenceRuns runs;
	private final Contents contents;
	private final GitConnections connections;
	private final GitHost gitHost;

	PracticalGradingSources(ReferenceRuns runs, Contents contents, GitConnections connections, GitHost gitHost) {
		this.runs = runs;
		this.contents = contents;
		this.connections = connections;
		this.gitHost = gitHost;
	}

	@Override
	public String requester() {
		return ReferenceRunService.REQUESTER;
	}

	@Override
	public InputStream open(String ref) throws IOException {
		SourceRef source = SourceRef.parse(ref).orElseThrow(() -> new IOException("La referencia no se entiende."));
		if (source.kind() != SourceRef.Kind.REFERENCE_SOURCE && source.kind() != SourceRef.Kind.REFERENCE_TESTS) {
			throw new IOException("Todavía no se entregan los archivos de una entrega.");
		}
		ReferenceRun run = runs.findById(source.submissionId())
				.orElseThrow(() -> new IOException("No hay una prueba con esa referencia."));
		PracticalContent content = contents.findByChallengeId(run.challengeId())
				.orElseThrow(() -> new IOException("El desafío no tiene contenido."));
		GitConnection connection = connections.findFirstBy().filter(GitConnection::isActive)
				.filter(found -> found.isAccount(content.templateOwner()))
				.orElseThrow(() -> new IOException("No hay una conexión con la cuenta de la plantilla."));
		String commit = source.kind() == SourceRef.Kind.REFERENCE_SOURCE ? run.version().mainSha()
				: run.version().testsSha();
		GitRepository template = new GitRepository(connection.installationId(), content.templateOwner(),
				content.templateName());
		return new GZIPInputStream(gitHost.tarball(template, commit));
	}
}
