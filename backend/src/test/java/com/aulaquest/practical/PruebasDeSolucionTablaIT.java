package com.aulaquest.practical;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
import org.springframework.jdbc.core.JdbcTemplate;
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
	private JdbcTemplate jdbc;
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
			prueba.ran(prueba.requestKey(), Outcome.MEMORY_LIMIT, IMAGEN, suites, cantidades, AHORA, AHORA.plusSeconds(1));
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
			assertThat(porEncolar(AHORA)).containsExactlyInAnyOrder(publicar.id(), ajena.id());
			assertThat(porEncolar(AHORA.minusSeconds(1))).isEmpty();
			// La que pidió el sistema no gasta cupo.
			assertThat(runs.countByChallengeIdAndRequestedByIsNotNullAndCreatedAtAfter(desafio,
					AHORA.minusSeconds(86_400))).isEqualTo(1);
			assertThat(runs.countByChallengeIdAndRequestedByIsNotNullAndCreatedAtAfter(desafio, AHORA)).isZero();
			assertThat(runs.countByStatusAndRequestedByIsNotNull(ReferenceRunStatus.QUEUED)).isEqualTo(2);
		});
		TenantScope.run(organizations.create().id(), () -> assertThat(porEncolar(AHORA)).isEmpty());
	}

	@Test
	void las_que_esperan_su_hora_no_tapan_a_la_que_esta_lista() {
		TenantScope.run(organizations.create().id(), () -> {
			// 100 más viejas, todas para dentro de 10 minutos.
			IntStream.range(0, 100).forEach(i -> runs.saveAndFlush(ReferenceRun.control(contenido(UUID.randomUUID()),
					VERSION, null, AHORA.plusSeconds(600), AHORA.minusSeconds(100))));
			UUID lista = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA)).id();
			ReferenceRun encolada = control(contenido(UUID.randomUUID()), null, AHORA);
			encolada.enqueued();
			runs.saveAndFlush(encolada);

			assertThat(porEncolar(AHORA)).containsExactly(lista);
			assertThat(runs.findTop100ByStatusAndNextJobAtIsNullOrderByCreatedAtAscIdAsc(ReferenceRunStatus.QUEUED))
					.extracting(ReferenceRun::id).containsExactly(encolada.id());
		});
	}

	/** Seis que la leyeron en cola quieren cerrarla a la vez: la cierra una sola. */
	@Test
	void con_seis_hilos_una_prueba_se_cierra_una_sola_vez() throws Exception {
		UUID organizacion = organizations.create().id();
		TransactionTemplate transaccion = new TransactionTemplate(transactions);
		try (ExecutorService hilos = Executors.newFixedThreadPool(6)) {
			for (int vuelta = 0; vuelta < 10; vuelta++) {
				UUID[] id = new UUID[1];
				TenantScope.run(organizacion,
						() -> id[0] = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA)).id());
				CyclicBarrier juntos = new CyclicBarrier(6);
				Callable<Boolean> cerrar = () -> {
					try {
						TenantScope.run(organizacion, () -> transaccion.executeWithoutResult(estado -> {
							runs.findById(id[0]).orElseThrow();
							esperar(juntos);
							locks.lockReferenceRun(id[0]).orElseThrow().supersede(AHORA);
						}));
						return true;
					} catch (IllegalStateException yaCerrada) {
						return false;
					}
				};
				int cierres = 0;
				for (Future<Boolean> intento : hilos.invokeAll(Collections.nCopies(6, cerrar), 30, TimeUnit.SECONDS)) {
					cierres += intento.get() ? 1 : 0;
				}
				assertThat(cierres).as("vuelta %d", vuelta).isEqualTo(1);
			}
		}
	}

	private static void esperar(CyclicBarrier juntos) {
		try {
			juntos.await(10, TimeUnit.SECONDS);
		} catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
			throw new AssertionError(e);
		}
	}

	private List<UUID> porEncolar(Instant ahora) {
		return runs.findTop100ByStatusAndNextJobAtLessThanEqualOrderByNextJobAtAscIdAsc(ReferenceRunStatus.QUEUED, ahora)
				.stream().map(ReferenceRun::id).toList();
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
		prueba.ran(prueba.requestKey(), Outcome.COMPLETED, IMAGEN, List.of(new SuiteRun("basicos", 1, 1, null)), Map.of("basicos", 1), cuando,
				cuando);
		prueba.pass(cuando);
		return runs.saveAndFlush(prueba);
	}

	/** Cada restricción, contra una fila válida a la que se le cambia una cosa: la base la rechaza aunque el código no. */
	@Test
	void la_tabla_rechaza_lo_que_la_prueba_no_puede_ser() {
		TenantScope.run(organizations.create().id(), () -> {
			UUID control = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA)).id();
			UUID publicar = runs.saveAndFlush(ReferenceRun.publish(contenido(UUID.randomUUID()), VERSION,
					UUID.randomUUID(), AHORA)).id();

			rechazado("purpose", control, "purpose = 'OTRO'");
			rechazado("status", control, "status = 'OTRO', finished_at = now(), next_job_at = NULL");
			rechazado("round", control, "round = 3");
			rechazado("round", publicar, "round = 4");
			rechazado("job_count", control, "job_count = 4");
			rechazado("requested", publicar, "requested_by = NULL");
			rechazado("outcome", control, "outcome = 'OTRO', run_key = request_key, run_started_at = now(), "
					+ "run_finished_at = now()");
			rechazado("size", control, "suites = to_jsonb(repeat('x', 65535))");
			rechazado("size", control, "suite_counts = to_jsonb(repeat('x', 65535))");
			rechazado("times", control, corrida("COMPLETED") + ", run_finished_at = now() - interval '1 second'");
			rechazado("run", control, "outcome = 'COMPLETED'");
			rechazado("run", control, "run_key = request_key");
			rechazado("finished", control, "finished_at = now()");
			rechazado("finished", control, "status = 'SUPERSEDED'");
			rechazado("finished", control, "status = 'SUPERSEDED', finished_at = now()");
			rechazado("reason", control, "reason = 'ALGO'");
			rechazado("reason", control, "status = 'FAILED', finished_at = now(), next_job_at = NULL");
			// Sin haber corrido, o con la corrida de otra vuelta, no hay veredicto.
			String desaprobada = ", status = 'NOT_PASSED', reason = 'X', finished_at = now(), next_job_at = NULL";
			rechazado("verdict", control, desaprobada.substring(2));
			rechazado("verdict", control, corrida("COMPLETED") + ", run_key = 'ref:otra'" + desaprobada);
			String aprobada = ", status = 'PASSED', finished_at = now(), next_job_at = NULL, image = 'sha256:a', "
					+ "suite_counts = '[]'";
			rechazado("passed", control, corrida("TIMEOUT") + aprobada);
			rechazado("passed", publicar, corrida("COMPLETED") + aprobada);
			rechazado("passed", control, corrida("COMPLETED") + aprobada.replace("'sha256:a'", "NULL"));
			// La fila sirve: con todo en orden, aprueba.
			assertThat(cambiar(control, corrida("COMPLETED") + aprobada)).isEqualTo(1);
			assertThat(cambiar(publicar, "round = 2, " + corrida("COMPLETED") + aprobada)).isEqualTo(1);
		});
	}

	@Test
	void dos_pruebas_no_comparten_la_clave_de_un_trabajo() {
		TenantScope.run(organizations.create().id(), () -> {
			ReferenceRun primera = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA));
			UUID segunda = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA)).id();

			assertThatThrownBy(() -> cambiar(segunda, "request_key = '" + primera.requestKey() + "'"))
					.hasMessageContaining("practical_reference_run_request_key");
		});
	}

	private static String corrida(String outcome) {
		return "outcome = '" + outcome + "', run_key = request_key, run_started_at = now(), run_finished_at = now()";
	}

	/** Las asignaciones repetidas no valen en SQL: la última pisa a la anterior. */
	private int cambiar(UUID id, String cambio) {
		Map<String, String> columnas = new LinkedHashMap<>();
		for (String parte : cambio.split(", (?=[a-z_]+ = )")) {
			columnas.put(parte.substring(0, parte.indexOf(' ')), parte);
		}
		return jdbc.update("UPDATE practical_reference_run SET " + String.join(", ", columnas.values()) + " WHERE id = ?",
				id);
	}

	private void rechazado(String restriccion, UUID id, String cambio) {
		assertThatThrownBy(() -> cambiar(id, cambio)).as(cambio)
				.hasMessageContaining("practical_reference_run_" + restriccion + "_check");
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
