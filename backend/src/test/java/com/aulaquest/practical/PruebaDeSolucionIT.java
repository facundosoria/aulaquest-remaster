package com.aulaquest.practical;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grading.Cola;
import com.aulaquest.grading.Trabajador;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.event.GradingFinished;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.PlantillaDePrueba.Desafio;
import com.aulaquest.practical.application.ReferenceRunListener;
import com.aulaquest.practical.application.ReferenceRunService;
import com.aulaquest.practical.application.ReferenceRunSweep;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.ReferenceRunStatus;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.GitConnections;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.testsupport.FakeGitHub;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/**
 * La prueba de la solución de punta a punta, sin pantalla: se pide, un worker la corrige por HTTP y se cierra sola.
 * Criterios 14, 16 a 18 y la segunda vuelta del 40 de {@code grading-confianza}.
 */
@IntegrationTest
class PruebaDeSolucionIT {

	private static final String A = "sha256:" + "a".repeat(64);
	private static final String B = "sha256:" + "b".repeat(64);
	private static final String C = "sha256:" + "c".repeat(64);
	/** Pasados los 10 minutos entre las dos corridas de un control. */
	private static final Duration DESPUES = Duration.ofMinutes(11);

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private FakeGitHub gitHub;
	@Autowired
	private GitConnections connections;
	@Autowired
	private Contents contents;
	@Autowired
	private ReferenceRunService service;
	@Autowired
	private ReferenceRunSweep sweep;
	@Autowired
	private ReferenceRunListener listener;
	@Autowired
	private ReferenceRuns runs;
	@Autowired
	private GradingQueue queue;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PlatformTransactionManager transactions;
	@Autowired
	private Clock clock;
	@Autowired
	private List<ScheduledTaskHolder> schedulers;
	@LocalServerPort
	private int puerto;

	private PlantillaDePrueba escuela;

	@BeforeEach
	void preparar() {
		PlantillaDePrueba.limpiar(jdbc);
		escuela = new PlantillaDePrueba(organizations, gitHub, connections, contents);
	}

	@AfterEach
	void limpiar() {
		PlantillaDePrueba.limpiar(jdbc);
	}

	// Criterio 14

	@Test
	void aprueba_con_dos_corridas_iguales_y_no_deja_intentos_entregas_ni_monedas() {
		ReferenceRun prueba = pedir(escuela.verificado());

		correr(aprobado(10, A));
		ReferenceRun enCurso = leer(prueba);
		assertThat(enCurso.status()).isEqualTo(ReferenceRunStatus.QUEUED);
		assertThat(enCurso.round()).isEqualTo(2);
		correr(aprobado(10, A));

		ReferenceRun terminada = leer(prueba);
		assertThat(terminada.status()).isEqualTo(ReferenceRunStatus.PASSED);
		assertThat(terminada.suiteCounts()).containsExactly(java.util.Map.entry("basicos", 10));
		assertThat(terminada.image()).isEqualTo(A);
		assertThat(terminada.runStartedAt()).isNotNull().isBeforeOrEqualTo(terminada.runFinishedAt());
		// Criterio 18.
		for (String tabla : List.of("challenges_attempt", "practical_submission", "practical_workspace",
				"economy_account")) {
			assertThat(jdbc.queryForObject("SELECT count(*) FROM " + tabla + " WHERE organization_id = ?",
					Integer.class, escuela.organizacion)).as(tabla).isZero();
		}
	}

	@Test
	void con_cantidades_distintas_no_aprueba() {
		ReferenceRun prueba = pedir(escuela.verificado());

		correr(aprobado(10, A));
		correr(aprobado(9, A));

		assertThat(leer(prueba).status()).isEqualTo(ReferenceRunStatus.NOT_PASSED);
		assertThat(leer(prueba).reason()).isEqualTo("UNSTABLE_TEST_COUNT");
	}

	@Test
	void si_cambia_la_imagen_se_repite_una_vez_y_a_la_segunda_queda_sin_poder_probarse() {
		ReferenceRun estable = pedir(escuela.verificado());
		correr(aprobado(10, A));
		correr(aprobado(10, B));
		assertThat(leer(estable).round()).isEqualTo(3);
		correr(aprobado(10, B));
		assertThat(leer(estable).status()).isEqualTo(ReferenceRunStatus.PASSED);
		assertThat(leer(estable).image()).isEqualTo(B);

		ReferenceRun inestable = pedir(escuela.verificado());
		correr(aprobado(10, A));
		correr(aprobado(10, B));
		correr(aprobado(10, C));
		assertThat(leer(inestable).status()).isEqualTo(ReferenceRunStatus.FAILED);
		assertThat(leer(inestable).reason()).isEqualTo("IMAGE_CHANGED");
	}

	// Criterio 40: el control

	@Test
	void un_control_que_no_aprueba_corre_otra_vez_a_los_10_minutos_y_vale_esa() {
		ReferenceRun aprueba = pedir(publicado());

		correr(timeout());
		ReferenceRun esperando = leer(aprueba);
		assertThat(esperando.status()).isEqualTo(ReferenceRunStatus.QUEUED);
		assertThat(esperando.nextJobAt()).isAfter(clock.instant().plus(Duration.ofMinutes(9)));
		sweep.sweep(clock.instant());
		assertThat(worker().pedir("w1", "java21-junit").status()).isEqualTo(204);
		sweep.sweep(clock.instant().plus(DESPUES));
		correr(aprobado(10, A));
		assertThat(leer(aprueba).status()).isEqualTo(ReferenceRunStatus.PASSED);

		ReferenceRun falla = pedir(publicado());
		correr(timeout());
		sweep.sweep(clock.instant().plus(DESPUES));
		correr(timeout());
		assertThat(leer(falla).status()).isEqualTo(ReferenceRunStatus.NOT_PASSED);
		assertThat(leer(falla).reason()).isEqualTo("TIMEOUT");
	}

	// Criterio 16

	@Test
	void una_falla_de_la_maquina_se_reintenta_hasta_3_y_sin_aviso_la_cierra_la_tarea() {
		ReferenceRun prueba = pedir(escuela.verificado());

		for (int trabajo = 1; trabajo <= 3; trabajo++) {
			assertThat(leer(prueba).jobCount()).isEqualTo(trabajo);
			// Falla en la base, sin evento: como un aviso perdido.
			Cola.vaciar(jdbc);
			assertThat(leer(prueba).status()).isEqualTo(ReferenceRunStatus.QUEUED);
			sweep.sweep(clock.instant());
		}

		assertThat(leer(prueba).status()).isEqualTo(ReferenceRunStatus.FAILED);
		assertThat(leer(prueba).reason()).isEqualTo("GRADER_FAILED");
	}

	@Test
	void un_corredor_que_muere_no_desaprueba_y_al_tercero_queda_fallida_con_su_motivo() {
		ReferenceRun prueba = pedir(escuela.verificado());

		for (int trabajo = 1; trabajo <= 3; trabajo++) {
			correr("{\"outcome\":\"REJECTED\",\"reason\":\"KILLED_AFTER_START\",\"suites\":[],\"stdout\":\"\","
					+ "\"stderr\":\"\",\"durationMs\":1}");
		}

		assertThat(leer(prueba).status()).isEqualTo(ReferenceRunStatus.FAILED);
		assertThat(leer(prueba).reason()).isEqualTo("KILLED_AFTER_START");
	}

	@Test
	void si_el_reloj_retrocede_durante_la_corrida_se_toma_como_falla_de_la_maquina() {
		ReferenceRun prueba = pedir(escuela.verificado());
		Trabajador.Tomado tomado = worker().tomar("w1", "java21-junit");
		jdbc.update("UPDATE grading_job SET started_at = now() + interval '1 hour' WHERE id = ?", tomado.jobId());

		assertThat(worker().mandar(tomado.jobId(), tomado.lease(), aprobado(10, A)).status()).isEqualTo(200);

		ReferenceRun despues = leer(prueba);
		assertThat(despues.status()).isEqualTo(ReferenceRunStatus.QUEUED);
		assertThat(despues.jobCount()).isEqualTo(2);
		assertThat(despues.runKey()).isNull();
	}

	@Test
	void con_la_cola_llena_la_segunda_vuelta_espera_y_la_encola_la_tarea() {
		ReferenceRun prueba = pedir(escuela.verificado());
		Trabajador.Tomado tomado = worker().tomar("w1", "java21-junit");
		Cola cola = new Cola(queue, new TransactionTemplate(transactions));
		for (int i = 0; i < 100; i++) {
			cola.encolar(escuela.organizacion, Cola.pedido("relleno-" + UUID.randomUUID(), null));
		}

		worker().mandar(tomado.jobId(), tomado.lease(), aprobado(10, A));
		sweep.sweep(clock.instant());

		ReferenceRun esperando = leer(prueba);
		assertThat(esperando.status()).isEqualTo(ReferenceRunStatus.QUEUED);
		assertThat(esperando.round()).isEqualTo(2);
		assertThat(esperando.nextJobAt()).isNotNull();

		Cola.vaciar(jdbc);
		sweep.sweep(clock.instant());
		assertThat(leer(prueba).nextJobAt()).isNull();
		correr(aprobado(10, A));
		assertThat(leer(prueba).status()).isEqualTo(ReferenceRunStatus.PASSED);
	}

	// La tarea

	/** En los tests las tareas no se disparan solas: acá corre lo que quedó registrado. */
	@Test
	void la_tarea_queda_programada_cada_minuto_y_recorre_las_pruebas() {
		ReferenceRun prueba = pedir(escuela.verificado());
		// Termina el trabajo sin que nadie avise.
		Cola.vaciar(jdbc);
		List<ScheduledTask> tareas = schedulers.stream().flatMap(holder -> holder.getScheduledTasks().stream())
				.filter(tarea -> tarea.toString().contains("ReferenceRunJob.sweepReferenceRuns")).toList();
		assertThat(tareas).singleElement().extracting(ScheduledTask::getTask).isInstanceOfSatisfying(CronTask.class,
				cron -> assertThat(cron.getExpression()).isEqualTo("30 * * * * *"));

		tareas.getFirst().getTask().getRunnable().run();

		assertThat(leer(prueba).jobCount()).isEqualTo(2);
	}

	@Test
	void una_prueba_que_falla_no_frena_a_las_demas_en_el_barrido() {
		ReferenceRun rota = pedir(escuela.verificado());
		ReferenceRun sana = pedir(escuela.verificado());
		Cola.vaciar(jdbc);
		jdbc.execute("CREATE FUNCTION prueba_rota() RETURNS trigger LANGUAGE plpgsql AS "
				+ "$$ BEGIN RAISE EXCEPTION 'a propósito'; END $$");
		try {
			jdbc.execute("CREATE TRIGGER prueba_rota BEFORE UPDATE ON practical_reference_run FOR EACH ROW "
					+ "WHEN (OLD.id = '" + rota.id() + "') EXECUTE FUNCTION prueba_rota()");
			sweep.sweep(clock.instant());
		}
		finally {
			jdbc.execute("DROP TRIGGER IF EXISTS prueba_rota ON practical_reference_run");
			jdbc.execute("DROP FUNCTION prueba_rota()");
		}

		assertThat(leer(rota).jobCount()).isEqualTo(1);
		assertThat(leer(sana).jobCount()).isEqualTo(2);
	}

	// El oyente

	@Test
	void si_el_oyente_falla_el_worker_recibe_200_y_la_cierra_la_tarea() {
		ReferenceRun prueba = pedir(publicado());
		jdbc.execute("CREATE FUNCTION prueba_no_se_toca() RETURNS trigger LANGUAGE plpgsql AS "
				+ "$$ BEGIN RAISE EXCEPTION 'a propósito'; END $$");
		try {
			jdbc.execute("CREATE TRIGGER prueba_no_se_toca BEFORE UPDATE ON practical_reference_run FOR EACH ROW "
					+ "WHEN (OLD.id = '" + prueba.id() + "') EXECUTE FUNCTION prueba_no_se_toca()");
			correr(aprobado(10, A));
			assertThat(leer(prueba).status()).isEqualTo(ReferenceRunStatus.QUEUED);
			// El commit del worker ya pasó; el oyente, llamado solo, tampoco deja salir la falla.
			assertThatCode(() -> listener.on(aviso(prueba.requestKey()))).doesNotThrowAnyException();
		}
		finally {
			jdbc.execute("DROP TRIGGER IF EXISTS prueba_no_se_toca ON practical_reference_run");
			jdbc.execute("DROP FUNCTION prueba_no_se_toca()");
		}

		sweep.sweep(clock.instant());

		assertThat(leer(prueba).status()).isEqualTo(ReferenceRunStatus.PASSED);
	}

	@Test
	void el_mismo_aviso_repetido_no_cambia_nada() {
		ReferenceRun prueba = pedir(escuela.verificado());
		String primera = prueba.requestKey();
		correr(aprobado(10, A));
		ReferenceRun antes = leer(prueba);
		GradingFinished aviso = aviso(primera);
		listener.on(aviso);
		listener.on(aviso);

		ReferenceRun despues = leer(prueba);
		assertThat(despues.requestKey()).isEqualTo(antes.requestKey());
		assertThat(despues.status()).isEqualTo(ReferenceRunStatus.QUEUED);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM grading_job WHERE organization_id = ?", Integer.class,
				escuela.organizacion)).isEqualTo(2);
	}

	// Criterio 17

	@Test
	void si_el_contenido_cambia_mientras_corre_no_vale_y_se_puede_pedir_otra() {
		Desafio desafio = escuela.verificado();
		ReferenceRun vieja = pedir(desafio);
		Trabajador.Tomado tomado = worker().tomar("w1", "java21-junit");
		escuela.verificarOtra(desafio);

		worker().mandar(tomado.jobId(), tomado.lease(), aprobado(10, A));

		assertThat(leer(vieja).status()).isEqualTo(ReferenceRunStatus.SUPERSEDED);
		assertThat(pedir(desafio).id()).isNotEqualTo(vieja.id());
	}

	private GradingFinished aviso(String clave) {
		UUID trabajo = jdbc.queryForObject("SELECT id FROM grading_job WHERE request_key = ?", UUID.class, clave);
		return new GradingFinished(escuela.organizacion, trabajo, "practical", clave, JobStatus.DONE, null,
				Instant.now());
	}

	private Desafio publicado() {
		Desafio desafio = escuela.verificado();
		escuela.publicar(desafio);
		return desafio;
	}

	private ReferenceRun pedir(Desafio desafio) {
		return TenantScope.call(escuela.organizacion, () -> service.request(desafio.id(), UUID.randomUUID()));
	}

	private ReferenceRun leer(ReferenceRun prueba) {
		return TenantScope.call(escuela.organizacion, () -> runs.findById(prueba.id()).orElseThrow());
	}

	private Trabajador worker() {
		return new Trabajador(puerto);
	}

	/** El worker toma el único trabajo que hay y manda su resultado. */
	private void correr(String resultado) {
		Trabajador.Tomado tomado = worker().tomar("w1", "java21-junit");
		Trabajador.Respuesta respuesta = worker().mandar(tomado.jobId(), tomado.lease(), resultado);
		assertThat(respuesta.status()).as(respuesta.cuerpo()).isEqualTo(200);
	}

	private static String aprobado(int pruebas, String imagen) {
		String resultado = Trabajador.completado("basicos", "100", "100", pruebas, pruebas);
		return resultado.substring(0, resultado.length() - 1) + ",\"image\":\"" + imagen + "\"}";
	}

	private static String timeout() {
		return "{\"outcome\":\"TIMEOUT\",\"suites\":[],\"stdout\":\"\",\"stderr\":\"\",\"durationMs\":1}";
	}
}
