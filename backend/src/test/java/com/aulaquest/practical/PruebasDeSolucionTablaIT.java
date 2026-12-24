package com.aulaquest.practical;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.practical.domain.rules.ContentRules;
import com.aulaquest.practical.domain.rules.ContentRules.CheckedContent;
import com.aulaquest.practical.domain.rules.ContentRules.ContentInput;
import com.aulaquest.practical.domain.rules.ContentRules.SuiteInput;
import com.aulaquest.practical.domain.rules.ContentVersion;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La tabla de pruebas de la solución: sus restricciones. */
@IntegrationTest
class PruebasDeSolucionTablaIT {

	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");
	private static final ContentVersion VERSION = new ContentVersion("a".repeat(40), "b".repeat(40), "c".repeat(64));

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private Contents contents;
	@Autowired
	private ReferenceRuns runs;

	@Test
	void una_sola_en_cola_por_desafio_y_organizacion_y_solo_con_contenido() {
		UUID a = organizations.create().id();
		UUID b = organizations.create().id();
		UUID desafio = UUID.randomUUID();

		for (UUID organizacion : List.of(a, b)) {
			TenantScope.run(organizacion, () -> {
				contenido(desafio);
				assertThatCode(() -> runs.saveAndFlush(control(desafio, null, AHORA))).doesNotThrowAnyException();
			});
		}
		TenantScope.run(a, () -> {
			assertThatThrownBy(() -> runs.saveAndFlush(control(desafio, null, AHORA)))
					.isInstanceOf(DataIntegrityViolationException.class)
					.hasMessageContaining(ReferenceRun.QUEUED_CONSTRAINT);
			assertThatThrownBy(() -> runs.saveAndFlush(control(UUID.randomUUID(), null, AHORA)))
					.isInstanceOf(DataIntegrityViolationException.class)
					.hasMessageContaining("practical_reference_run_content_fkey");
		});
	}

	private static ReferenceRun control(UUID desafio, UUID quien, Instant cuando) {
		return ReferenceRun.control(desafio, VERSION, quien, cuando, cuando);
	}

	private UUID contenido(UUID desafio) {
		CheckedContent contenido = ContentRules.check(new ContentInput("escuela/plantilla", "java21-junit", null, null,
				List.of(new SuiteInput("basicos", List.of("MainTest"), 10, 100))), "escuela");
		contents.saveAndFlush(new PracticalContent(desafio, contenido, UUID.randomUUID(), AHORA));
		return desafio;
	}
}
