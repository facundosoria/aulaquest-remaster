package com.aulaquest.practical;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.grading.Cola;
import com.aulaquest.grading.Trabajador;
import com.aulaquest.grading.application.LeaseExpirySweep;
import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.GradingJobs;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingSources;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemKind;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.PlantillaDePrueba.Desafio;
import com.aulaquest.practical.application.ReferenceRunService;
import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.ReferenceRunPurpose;
import com.aulaquest.practical.domain.ReferenceRunStatus;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.GitConnections;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.practical.domain.rules.SourceRef;
import com.aulaquest.practical.spi.PracticalProblem;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Pedir la prueba de la solución: criterios 12, 13 y 38 de {@code grading-confianza}. */
@IntegrationTest
class PedidoDePruebaDeSolucionIT {

	private static final UUID DOCENTE = UUID.randomUUID();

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
	private ReferenceRuns runs;
	@Autowired
	private GradingJobs jobs;
	@Autowired
	private GradingQueue queue;
	@Autowired
	private List<GradingSources> sources;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PlatformTransactionManager transactions;
	@Autowired
	private LeaseExpirySweep leases;
	@LocalServerPort
	private int puerto;

	@BeforeEach
	@AfterEach
	void limpiar() {
		PlantillaDePrueba.limpiar(jdbc);
	}

	@Test
	void sin_verificar_es_409_y_verificado_queda_un_trabajo_sin_alumno() {
		PlantillaDePrueba escuela = escuela();
		assertThat(rechazo(escuela, UUID.randomUUID())).isEqualTo(ProblemType.CONFLICT);

		Desafio desafio = escuela.verificado();
		ReferenceRun prueba = pedir(escuela, desafio.id());

		assertThat(prueba.status()).isEqualTo(ReferenceRunStatus.QUEUED);
		assertThat(prueba.purpose()).isEqualTo(ReferenceRunPurpose.PUBLISH);
		assertThat(prueba.requestedBy()).isEqualTo(DOCENTE);
		assertThat(prueba.nextJobAt()).isNull();
		assertThat(prueba.version().mainSha()).isEqualTo(desafio.main());
		escuela.en(() -> {
			GradingJobView trabajo = jobs.findByKey("practical", prueba.requestKey()).orElseThrow();
			assertThat(trabajo.studentId()).isNull();
		});
		assertThat(pedir(escuela, desafio.id()).id()).isEqualTo(prueba.id());
		assertThat(trabajos(escuela)).isEqualTo(1);
	}

	@Test
	void de_un_desafio_publicado_es_un_control() {
		PlantillaDePrueba escuela = escuela();
		Desafio desafio = escuela.verificado();
		escuela.publicar(desafio);

		assertThat(pedir(escuela, desafio.id()).purpose()).isEqualTo(ReferenceRunPurpose.CONTROL);
	}

	@Test
	void con_otra_version_la_anterior_queda_reemplazada() {
		PlantillaDePrueba escuela = escuela();
		Desafio desafio = escuela.verificado();
		ReferenceRun anterior = pedir(escuela, desafio.id());
		escuela.verificarOtra(desafio);

		ReferenceRun nueva = pedir(escuela, desafio.id());

		assertThat(nueva.id()).isNotEqualTo(anterior.id());
		escuela.en(() -> assertThat(runs.findById(anterior.id()).orElseThrow().status())
				.isEqualTo(ReferenceRunStatus.SUPERSEDED));
	}

	@Test
	void dos_pedidos_a_la_vez_devuelven_la_misma() throws Exception {
		PlantillaDePrueba escuela = escuela();
		try (ExecutorService hilos = Executors.newFixedThreadPool(4)) {
			for (int vuelta = 0; vuelta < 5; vuelta++) {
				Desafio desafio = escuela.verificado();
				Callable<UUID> pedir = () -> pedir(escuela, desafio.id()).id();
				List<UUID> ids = new ArrayList<>();
				for (Future<UUID> pedido : hilos.invokeAll(Collections.nCopies(4, pedir), 30, TimeUnit.SECONDS)) {
					ids.add(pedido.get());
				}
				assertThat(ids).containsOnly(ids.getFirst());
				Cola.vaciar(jdbc);
				escuela.en(() -> new TransactionTemplate(transactions).executeWithoutResult(estado -> jdbc.update(
						"UPDATE practical_reference_run SET status = 'SUPERSEDED', finished_at = now() WHERE id = ?",
						ids.getFirst())));
			}
		}
	}

	@Test
	void el_undecimo_de_la_hora_de_un_desafio_es_429_y_no_queda_nada() {
		PlantillaDePrueba escuela = escuela();
		Desafio desafio = escuela.verificado();
		ReferenceRun ultima = pedir(escuela, desafio.id());
		for (int i = 2; i <= 10; i++) {
			desafio = escuela.verificarOtra(desafio);
			// El worker va al día: solo se mira el cupo por hora.
			Cola.vaciar(jdbc);
			ultima = pedir(escuela, desafio.id());
		}
		desafio = escuela.verificarOtra(desafio);

		ProblemException rechazo = rechazoDe(escuela, desafio.id());

		assertThat(rechazo.type()).isEqualTo(PracticalProblem.REFERENCE_BUSY);
		assertThat(rechazo.properties()).containsEntry("retryAfterSeconds", 600);
		assertThat(trabajos(escuela)).isEqualTo(10);
		UUID id = ultima.id();
		// El reemplazo de la anterior también se deshizo.
		escuela.en(() -> assertThat(runs.findById(id).orElseThrow().status()).isEqualTo(ReferenceRunStatus.QUEUED));
	}

	@Test
	void el_sexto_en_curso_de_la_organizacion_es_429() {
		PlantillaDePrueba escuela = escuela();
		for (int i = 0; i < 5; i++) {
			pedir(escuela, escuela.verificado().id());
		}
		Desafio sexto = escuela.verificado();

		ProblemException rechazo = rechazoDe(escuela, sexto.id());

		assertThat(rechazo.type()).isEqualTo(PracticalProblem.REFERENCE_BUSY);
		assertThat(rechazo.properties()).containsEntry("retryAfterSeconds", 60);
		assertThat(trabajos(escuela)).isEqualTo(5);
		escuela.en(() -> assertThat(runs.findQueued(sexto.id())).isEmpty());
		// Otra organización tiene su cupo.
		PlantillaDePrueba otra = escuela();
		assertThat(pedir(otra, otra.verificado().id()).status()).isEqualTo(ReferenceRunStatus.QUEUED);
	}

	@Test
	void cambiar_la_version_no_libera_el_cupo_y_no_deja_llenar_la_cola_de_todos() {
		PlantillaDePrueba escuela = escuela();
		for (int i = 0; i < 10; i++) {
			Desafio desafio = escuela.verificado();
			for (int j = 0; j < 10; j++) {
				UUID id = desafio.id();
				catchThrowableOfType(ProblemException.class, () -> pedir(escuela, id));
				desafio = escuela.verificarOtra(desafio);
			}
		}

		assertThat(trabajos(escuela)).isEqualTo(5);
		PlantillaDePrueba otra = escuela();
		assertThat(pedir(otra, otra.verificado().id()).status()).isEqualTo(ReferenceRunStatus.QUEUED);
	}

	@Test
	void el_cupo_se_libera_cuando_el_trabajo_reemplazado_termina_o_vence() {
		PlantillaDePrueba escuela = escuela();
		Desafio desafio = escuela.verificado();
		pedir(escuela, desafio.id());
		for (int i = 2; i <= 5; i++) {
			desafio = escuela.verificarOtra(desafio);
			pedir(escuela, desafio.id());
		}
		desafio = escuela.verificarOtra(desafio);
		UUID id = desafio.id();
		assertThat(rechazo(escuela, id)).isEqualTo(PracticalProblem.REFERENCE_BUSY);
		Trabajador worker = new Trabajador(puerto);

		// El más viejo es de una reemplazada: termina.
		Trabajador.Tomado terminado = worker.tomar("w1", "java21-junit");
		assertThat(rechazo(escuela, id)).isEqualTo(PracticalProblem.REFERENCE_BUSY);
		assertThat(worker.mandar(terminado.jobId(), terminado.lease(),
				Trabajador.completado("basicos", "100", "100", 10, 10)).status()).isEqualTo(200);

		pedir(escuela, id);
		desafio = escuela.verificarOtra(desafio);
		assertThat(rechazo(escuela, id)).isEqualTo(PracticalProblem.REFERENCE_BUSY);

		// El siguiente vence dos veces sin resultado.
		UUID vencido = worker.tomar("w1", "java21-junit").jobId();
		leases.expire(Instant.now().plus(1, ChronoUnit.DAYS));
		assertThat(worker.tomar("w1", "java21-junit").jobId()).isEqualTo(vencido);
		leases.expire(Instant.now().plus(1, ChronoUnit.DAYS));
		escuela.en(() -> assertThat(jobs.find(vencido).orElseThrow().status()).isEqualTo(JobStatus.INFRA_FAILED));

		assertThat(pedir(escuela, id).status()).isEqualTo(ReferenceRunStatus.QUEUED);
	}

	@Test
	void con_pedidos_a_la_vez_el_cupo_de_la_organizacion_no_se_pasa() throws Exception {
		try (ExecutorService hilos = Executors.newFixedThreadPool(6)) {
			for (int vuelta = 0; vuelta < 5; vuelta++) {
				Cola.vaciar(jdbc);
				PlantillaDePrueba escuela = escuela();
				for (int i = 0; i < 4; i++) {
					pedir(escuela, escuela.verificado().id());
				}
				CyclicBarrier juntos = new CyclicBarrier(6);
				List<Callable<Boolean>> pedidos = new ArrayList<>();
				for (int i = 0; i < 6; i++) {
					UUID desafio = escuela.verificado().id();
					pedidos.add(() -> {
						juntos.await(10, TimeUnit.SECONDS);
						try {
							pedir(escuela, desafio);
							return true;
						}
						catch (ProblemException e) {
							return false;
						}
					});
				}
				int aceptados = 0;
				for (Future<Boolean> pedido : hilos.invokeAll(pedidos, 30, TimeUnit.SECONDS)) {
					aceptados += pedido.get() ? 1 : 0;
				}
				assertThat(aceptados).isEqualTo(1);
				assertThat(trabajos(escuela)).isEqualTo(5);
			}
		}
	}

	@Test
	void con_la_conexion_desactivada_o_de_otra_cuenta_no_entrega_los_archivos() {
		GradingSources practical = sources.stream().filter(s -> s.requester().equals("practical")).findFirst()
				.orElseThrow();
		PlantillaDePrueba desactivada = escuela();
		String ref = SourceRef.referenceSource(pedir(desactivada, desactivada.verificado().id()).id()).format();
		desactivada.en(() -> {
			GitConnection conexion = connections.findFirstBy().orElseThrow();
			conexion.disable(Instant.now());
			connections.saveAndFlush(conexion);
		});
		desactivada.en(() -> assertThatThrownBy(() -> practical.open(ref)).isInstanceOf(IOException.class));

		PlantillaDePrueba cambiada = escuela();
		String otra = SourceRef.referenceSource(pedir(cambiada, cambiada.verificado().id()).id()).format();
		cambiada.en(() -> {
			GitConnection conexion = connections.findFirstBy().orElseThrow();
			conexion.connect("otra-cuenta", conexion.installationId(), UUID.randomUUID(), Instant.now());
			connections.saveAndFlush(conexion);
		});
		cambiada.en(() -> assertThatThrownBy(() -> practical.open(otra)).isInstanceOf(IOException.class));
	}

	@Test
	void con_la_cola_llena_el_docente_recibe_429_y_no_queda_nada() {
		PlantillaDePrueba escuela = escuela();
		Desafio desafio = escuela.verificado();
		Cola cola = new Cola(queue, new TransactionTemplate(transactions));
		for (int i = 0; i < 100; i++) {
			cola.encolar(escuela.organizacion, Cola.pedido("relleno-" + UUID.randomUUID(), null));
		}

		assertThat(rechazo(escuela, desafio.id())).isEqualTo(ProblemType.GRADING_QUEUE_FULL);

		escuela.en(() -> assertThat(runs.findQueued(desafio.id())).isEmpty());
	}

	/** Criterio 38: la solución sale solo con las referencias de la prueba, y solo en su organización. */
	@Test
	void las_referencias_de_la_prueba_dan_cada_una_su_rama() throws IOException {
		PlantillaDePrueba escuela = escuela();
		Desafio desafio = escuela.verificado();
		ReferenceRun prueba = pedir(escuela, desafio.id());
		GradingSources practical = sources.stream().filter(s -> s.requester().equals("practical")).findFirst()
				.orElseThrow();
		String codigo = SourceRef.referenceSource(prueba.id()).format();
		String pruebas = SourceRef.referenceTests(prueba.id()).format();

		TenantScope.run(escuela.organizacion, () -> {
			assertThat(leer(practical, codigo)).contains("class Main {}").doesNotContain("solución");
			assertThat(leer(practical, pruebas)).contains("tests/reference/").contains("solución");
		});
		UUID otra = organizations.create().id();
		for (String ref : List.of(codigo, pruebas)) {
			TenantScope.run(otra, () -> assertThatThrownBy(() -> practical.open(ref)).isInstanceOf(IOException.class));
		}
		for (String ref : List.of("refsrc:", "refsrc:no-es-un-id", SourceRef.referenceSource(UUID.randomUUID()).format(),
				SourceRef.source(prueba.id()).format(), SourceRef.tests(prueba.id()).format())) {
			TenantScope.run(escuela.organizacion,
					() -> assertThatThrownBy(() -> practical.open(ref)).as(ref).isInstanceOf(IOException.class));
		}
	}

	private static String leer(GradingSources fuentes, String ref) {
		try (InputStream tar = fuentes.open(ref)) {
			return new String(tar.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private PlantillaDePrueba escuela() {
		return new PlantillaDePrueba(organizations, gitHub, connections, contents);
	}

	private ReferenceRun pedir(PlantillaDePrueba escuela, UUID desafio) {
		return TenantScope.call(escuela.organizacion, () -> service.request(desafio, DOCENTE));
	}

	private ProblemException rechazoDe(PlantillaDePrueba escuela, UUID desafio) {
		return catchThrowableOfType(ProblemException.class, () -> pedir(escuela, desafio));
	}

	private ProblemKind rechazo(PlantillaDePrueba escuela, UUID desafio) {
		return rechazoDe(escuela, desafio).type();
	}

	private int trabajos(PlantillaDePrueba escuela) {
		return jdbc.queryForObject("SELECT count(*) FROM grading_job WHERE organization_id = ?", Integer.class,
				escuela.organizacion);
	}
}
