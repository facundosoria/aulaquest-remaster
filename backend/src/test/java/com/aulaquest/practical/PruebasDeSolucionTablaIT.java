package com.aulaquest.practical;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.ReferenceRun.SuiteRun;
import com.aulaquest.practical.domain.ReferenceRunPurpose;
import com.aulaquest.practical.domain.ReferenceRunStatus;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.practical.domain.port.RowLocks;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La tabla de pruebas de la solución: sus restricciones, sus consultas y el bloqueo. */
@IntegrationTest
class PruebasDeSolucionTablaIT {

	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");
	private static final ContentVersion VERSION = new ContentVersion("a".repeat(40), "b".repeat(40), "c".repeat(64));
	private static final String IMAGEN = "sha256:" + "d".repeat(64);

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private Contents contents;
	@Autowired
	private ReferenceRuns runs;
	@Autowired
	private RowLocks locks;
	@Autowired
	private PlatformTransactionManager transactions;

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

	@Test
	void los_valores_mas_largos_entran_y_vuelven_iguales() {
		TenantScope.run(organizations.create().id(), () -> {
			UUID desafio = contenido(UUID.randomUUID());
			// 50 suites con ids de 64 y motivos de 100: lo más que dejan el contenido y el resultado.
			List<SuiteRun> suites = IntStream.range(0, ContentRules.MAX_SUITES)
					.mapToObj(i -> new SuiteRun("%064d".formatted(i), Integer.MAX_VALUE, Integer.MAX_VALUE,
							"R".repeat(100)))
					.toList();
			Map<String, Integer> cantidades = suites.stream()
					.collect(Collectors.toMap(SuiteRun::suiteId, SuiteRun::totalTests));

			ReferenceRun prueba = control(desafio, UUID.randomUUID(), AHORA);
			prueba.enqueued();
			prueba.ran(Outcome.MEMORY_LIMIT, IMAGEN, suites, cantidades, AHORA, AHORA.plusSeconds(1));
			prueba.notPass("R".repeat(100), AHORA);
			runs.saveAndFlush(prueba);

			ReferenceRun guardada = runs.findById(prueba.id()).orElseThrow();
			assertThat(guardada.suites()).isEqualTo(suites);
			assertThat(guardada.suiteCounts()).isEqualTo(cantidades);
			assertThat(guardada.image()).isEqualTo(IMAGEN);
			assertThat(guardada.reason()).hasSize(100);
			assertThat(guardada.version()).isEqualTo(VERSION);
			assertThat(guardada.runFinishedAt()).isEqualTo(AHORA.plusSeconds(1));
		});
	}

	@Test
	void las_consultas_separan_estado_version_desafio_y_quien_la_pidio() {
		UUID organizacion = organizations.create().id();
		TenantScope.run(organizacion, () -> {
			UUID desafio = contenido(UUID.randomUUID());
			UUID otro = contenido(UUID.randomUUID());
			UUID docente = UUID.randomUUID();
			ReferenceRun aprobada = aprobada(desafio, AHORA.minusSeconds(7200));
			ReferenceRun publicar = runs.saveAndFlush(ReferenceRun.publish(desafio, VERSION, docente, AHORA));
			ReferenceRun ajena = runs.saveAndFlush(control(otro, docente, AHORA));

			assertThat(runs.findQueued(desafio)).get().extracting(ReferenceRun::id).isEqualTo(publicar.id());
			assertThat(runs.findTop20ByChallengeIdOrderByCreatedAtDescIdDesc(desafio))
					.extracting(ReferenceRun::id).containsExactly(publicar.id(), aprobada.id());
			assertThat(ultima(desafio, ReferenceRunPurpose.CONTROL, VERSION.planHash()))
					.containsExactly(aprobada.id());
			assertThat(ultima(desafio, ReferenceRunPurpose.CONTROL, "e".repeat(64))).isEmpty();
			assertThat(runs.findTop100ByChallengeIdAndStatusAndMainShaAndTestsShaAndPlanHashOrderByRunStartedAtDescIdDesc(
					desafio, ReferenceRunStatus.PASSED, VERSION.mainSha(), VERSION.testsSha(), VERSION.planHash()))
					.extracting(ReferenceRun::id).containsExactly(aprobada.id());
			assertThat(runs.findTop100ByStatusOrderByCreatedAtAscIdAsc(ReferenceRunStatus.QUEUED))
					.extracting(ReferenceRun::id).containsExactlyInAnyOrder(publicar.id(), ajena.id());
			// La que pidió el sistema no gasta cupo.
			assertThat(runs.countByChallengeIdAndRequestedByIsNotNullAndCreatedAtAfter(desafio,
					AHORA.minusSeconds(86_400))).isEqualTo(1);
			assertThat(runs.countByChallengeIdAndRequestedByIsNotNullAndCreatedAtAfter(desafio, AHORA)).isZero();
			assertThat(runs.countByStatusAndRequestedByIsNotNull(ReferenceRunStatus.QUEUED)).isEqualTo(2);
		});
		TenantScope.run(organizations.create().id(), () -> assertThat(
				runs.findTop100ByStatusOrderByCreatedAtAscIdAsc(ReferenceRunStatus.QUEUED)).isEmpty());
	}

	@Test
	void el_bloqueo_relee_la_fila_aunque_ya_este_cargada() {
		UUID organizacion = organizations.create().id();
		TenantScope.run(organizacion, () -> {
			UUID id = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA)).id();
			TransactionTemplate transaccion = new TransactionTemplate(transactions);

			transaccion.executeWithoutResult(estado -> {
				assertThat(runs.findById(id).orElseThrow().status()).isEqualTo(ReferenceRunStatus.QUEUED);
				// Otra transacción la cierra y confirma, en otro hilo.
				CompletableFuture.runAsync(() -> TenantScope.run(organizacion, () -> transaccion.executeWithoutResult(
						otra -> locks.lockReferenceRun(id).orElseThrow().supersede(AHORA))))
						.orTimeout(10, TimeUnit.SECONDS).join();
				assertThat(locks.lockReferenceRun(id).orElseThrow().status()).isEqualTo(ReferenceRunStatus.SUPERSEDED);
			});
		});
	}

	private List<UUID> ultima(UUID desafio, ReferenceRunPurpose proposito, String hash) {
		return runs.findFirstByChallengeIdAndPurposeAndMainShaAndTestsShaAndPlanHashOrderByCreatedAtDescIdDesc(desafio,
				proposito, VERSION.mainSha(), VERSION.testsSha(), hash).map(ReferenceRun::id).stream().toList();
	}

	private ReferenceRun aprobada(UUID desafio, Instant cuando) {
		ReferenceRun prueba = control(desafio, null, cuando);
		prueba.enqueued();
		prueba.ran(Outcome.COMPLETED, IMAGEN, List.of(new SuiteRun("basicos", 1, 1, null)), Map.of("basicos", 1), cuando,
				cuando);
		prueba.pass(cuando);
		return runs.saveAndFlush(prueba);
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
