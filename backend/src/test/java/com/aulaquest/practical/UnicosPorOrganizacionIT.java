package com.aulaquest.practical;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.Submission;
import com.aulaquest.practical.domain.Workspace;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.Submissions;
import com.aulaquest.practical.domain.port.Workspaces;
import com.aulaquest.practical.domain.rules.ContentRules;
import com.aulaquest.practical.domain.rules.ContentRules.CheckedContent;
import com.aulaquest.practical.domain.rules.ContentRules.ContentInput;
import com.aulaquest.practical.domain.rules.ContentRules.SuiteInput;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Los ids de desafío y de intento los pone {@code challenges}: son únicos dentro de su organización, y una no se entera
 * de los de otra.
 */
@IntegrationTest
class UnicosPorOrganizacionIT {

	private static final Instant AHORA = Instant.parse("2026-12-22T12:00:00Z");
	private static final String COMMIT = "a".repeat(40);

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private Contents contents;
	@Autowired
	private Workspaces workspaces;
	@Autowired
	private Submissions submissions;

	@Test
	void el_mismo_id_en_otra_organizacion_vale_como_nuevo_y_en_la_misma_no_se_repite() {
		UUID a = organizations.create().id();
		UUID b = organizations.create().id();
		UUID desafio = UUID.randomUUID();
		UUID intento = UUID.randomUUID();
		CheckedContent contenido = ContentRules.check(new ContentInput("escuela/plantilla", "java21-junit", null, null,
				List.of(new SuiteInput("basicos", List.of("MainTest"), 10, 100))), "escuela");

		for (UUID organizacion : List.of(a, b)) {
			TenantScope.run(organizacion, () -> {
				assertThatCode(() -> contents.saveAndFlush(contenido(desafio, contenido))).doesNotThrowAnyException();
				assertThatCode(() -> workspaces.saveAndFlush(espacio(intento, desafio))).doesNotThrowAnyException();
				assertThatCode(() -> submissions.saveAndFlush(entrega(intento, desafio, 1))).doesNotThrowAnyException();
			});
		}

		TenantScope.run(a, () -> {
			choca(() -> contents.saveAndFlush(contenido(desafio, contenido)), "practical_content_challenge_key");
			choca(() -> workspaces.saveAndFlush(espacio(intento, desafio)), "practical_workspace_attempt_key");
			// Otro número: lo que frena es que ya hay una en cola.
			choca(() -> submissions.saveAndFlush(entrega(intento, desafio, 2)), Submission.QUEUED_CONSTRAINT);
		});
	}

	private static PracticalContent contenido(UUID desafio, CheckedContent contenido) {
		return new PracticalContent(desafio, contenido, UUID.randomUUID(), AHORA);
	}

	private static Workspace espacio(UUID intento, UUID desafio) {
		return new Workspace(intento, desafio, UUID.randomUUID(), UUID.randomUUID(), "escuela", AHORA);
	}

	private static Submission entrega(UUID intento, UUID desafio, int numero) {
		return Submission.queued(intento, desafio, UUID.randomUUID(), numero, COMMIT, ClosedBy.STUDENT, AHORA);
	}

	private static void choca(Runnable guardar, String restriccion) {
		assertThatThrownBy(guardar::run).isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining(restriccion);
	}
}
