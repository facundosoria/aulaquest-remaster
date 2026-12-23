package com.aulaquest.grading;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;

import com.aulaquest.grading.Trabajador.Bajada;
import com.aulaquest.grading.Trabajador.Respuesta;
import com.aulaquest.grading.Trabajador.Tomado;
import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.GradingJobs;
import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.SuiteResult;
import com.aulaquest.grading.spi.event.GradingFinished;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Criterios 7, 8, 10 a 13 y 15: el API del worker por HTTP, con la credencial de los tests. */
@IntegrationTest
class WorkerApiIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final long DIEZ_MIB = 10L * 1024 * 1024;

	private final TestOrganizations organizations;
	private final GradingJobs jobs;
	private final JdbcTemplate jdbc;
	private final FuentesDePrueba fuentes;
	private final ApplicationContext context;
	private final Cola cola;
	private final Trabajador worker;

	@Autowired
	WorkerApiIT(TestOrganizations organizations, GradingQueue queue, GradingJobs jobs, JdbcTemplate jdbc,
			FuentesDePrueba fuentes, PlatformTransactionManager transactions, ApplicationContext context,
			@LocalServerPort int puerto) {
		this.organizations = organizations;
		this.jobs = jobs;
		this.jdbc = jdbc;
		this.fuentes = fuentes;
		this.context = context;
		this.cola = new Cola(queue, new TransactionTemplate(transactions));
		this.worker = new Trabajador(puerto);
	}

	@BeforeEach
	@AfterEach
	void vaciarLaCola() {
		Cola.vaciar(jdbc);
	}

	// Criterio 7

	@Test
	void sin_la_credencial_es_401_y_no_se_entrega_nada() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		String cuerpo = "{\"workerId\":\"w1\",\"profiles\":[\"java21-junit\"]}";

		List<String> malas = new ArrayList<>(Arrays.asList(null, "", "Bearer", "Bearer ",
				"Bearer " + Trabajador.CREDENCIAL.substring(1), "Bearer " + Trabajador.CREDENCIAL + "x",
				"bearer " + Trabajador.CREDENCIAL,
				"Bearer  " + Trabajador.CREDENCIAL, "Basic " + Trabajador.CREDENCIAL, Trabajador.CREDENCIAL));
		for (String autorizacion : malas) {
			Respuesta respuesta = worker.pedirConCuerpo(cuerpo, autorizacion);
			assertThat(respuesta.status()).as("Authorization: %s", autorizacion).isEqualTo(401);
			assertThat(respuesta.tipo()).isEqualTo(PROBLEM + "unauthenticated");
		}
		assertThat(estado(ticket.jobId())).isEqualTo("QUEUED");
	}

	/** Toda ruta bajo el prefijo pasa por la puerta: sin credencial 401, con credencial y sin lease 404. */
	@Test
	void cada_ruta_del_worker_pide_la_credencial_y_las_de_un_trabajo_el_lease() {
		RequestMappingHandlerMapping mapping =
				context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
		List<String[]> rutas = new ArrayList<>();
		for (RequestMappingInfo info : mapping.getHandlerMethods().keySet()) {
			for (String patron : info.getPatternValues()) {
				if (patron.startsWith(Trabajador.PREFIJO)) {
					info.getMethodsCondition().getMethods()
							.forEach(metodo -> rutas.add(new String[] {metodo.name(), patron}));
				}
			}
		}
		assertThat(rutas).extracting(r -> r[0] + " " + r[1]).containsExactlyInAnyOrder(
				"POST " + Trabajador.PREFIJO + "/claims",
				"GET " + Trabajador.PREFIJO + "/jobs/{jobId}/source",
				"GET " + Trabajador.PREFIJO + "/jobs/{jobId}/tests",
				"POST " + Trabajador.PREFIJO + "/jobs/{jobId}/result");
		String jobId = UUID.randomUUID().toString();
		for (String[] ruta : rutas) {
			String camino = ruta[1].substring(Trabajador.PREFIJO.length()).replace("{jobId}", jobId);
			assertThat(llamar(ruta[0], camino, null, null)).as("%s %s sin credencial", ruta[0], camino).isEqualTo(401);
			if (ruta[1].contains("{jobId}")) {
				assertThat(llamar(ruta[0], camino, null, "Bearer " + Trabajador.CREDENCIAL))
						.as("%s %s sin lease", ruta[0], camino).isEqualTo(404);
			}
		}
		// Una ruta que no existe bajo el prefijo también pide la credencial.
		assertThat(llamar("GET", "/otra", null, null)).isEqualTo(401);
	}

	// Criterio 8

	@Test
	void el_worker_recibe_el_mas_viejo_de_sus_perfiles_sin_alumno_ni_organizacion() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		GradingTicket viejo = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		GradingTicket node = cola.encolar(escuela.id(), Cola.pedido("entrega-2", alumno, GradingProfile.NODE22_VITEST));
		cola.encolar(escuela.id(), Cola.pedido("entrega-3", alumno));

		Respuesta respuesta = worker.pedir("worker-1", "java21-junit");

		assertThat(respuesta.status()).isEqualTo(200);
		var json = respuesta.json();
		Set<String> campos = StreamSupport.stream(json.propertyNames().spliterator(), false).collect(Collectors.toSet());
		assertThat(campos).containsExactlyInAnyOrder("jobId", "lease", "leaseExpiresAt", "profile", "limits", "runPlan");
		assertThat(json.path("jobId").asString()).isEqualTo(viejo.jobId().toString());
		assertThat(json.path("lease").asString()).hasSize(43);
		assertThat(json.path("profile").asString()).isEqualTo("java21-junit");
		assertThat(json.path("limits").path("cpus").asDouble()).isEqualTo(2.0);
		assertThat(json.path("limits").path("pids").asInt()).isEqualTo(512);
		assertThat(json.path("limits").path("timeoutSeconds").asInt()).isEqualTo(120);
		assertThat(json.path("limits").path("memoryMb").asInt()).isEqualTo(1024);
		assertThat(json.path("runPlan").path("suites").get(0).path("id").asString()).isEqualTo("basicos");
		assertThat(respuesta.cuerpo()).doesNotContain(alumno.toString()).doesNotContain(escuela.id().toString())
				.doesNotContain(FuentesDePrueba.REQUESTER);
		assertThat(estado(viejo.jobId())).isEqualTo("RUNNING");
		assertThat(jdbc.queryForObject("SELECT lease_hash FROM grading_queue_entry WHERE job_id = ?", String.class,
				viejo.jobId())).hasSize(64).isNotEqualTo(json.path("lease").asString());

		assertThat(worker.tomar("worker-2", "node22-vitest").jobId()).isEqualTo(node.jobId());
		assertThat(worker.pedir("worker-3", "dotnet10-mstest").status()).isEqualTo(204);
	}

	@Test
	void un_pedido_de_trabajo_fuera_de_los_topes_es_400() {
		String cien = "w".repeat(100);
		assertThat(worker.pedir(cien, "java21-junit").status()).isEqualTo(204);
		for (String cuerpo : List.of(
				"{\"workerId\":\"" + cien + "w\",\"profiles\":[\"java21-junit\"]}",
				"{\"workerId\":\"con espacio\",\"profiles\":[\"java21-junit\"]}",
				"{\"workerId\":\"ñandú\",\"profiles\":[\"java21-junit\"]}",
				"{\"workerId\":\"\",\"profiles\":[\"java21-junit\"]}",
				"{\"profiles\":[\"java21-junit\"]}",
				"{\"workerId\":\"w1\",\"profiles\":[]}",
				"{\"workerId\":\"w1\"}",
				"{\"workerId\":\"w1\",\"profiles\":[\"java21-junit\",\"java21-junit\"]}",
				"{\"workerId\":\"w1\",\"profiles\":[\"JAVA21-JUNIT\"]}",
				"{\"workerId\":\"w1\",\"profiles\":[\"python\"]}",
				"{\"workerId\":\"w1\",\"profiles\":[null]}",
				"{\"workerId\":\"w1\",\"profiles\":" + IntStream.range(0, 11).mapToObj(i -> "\"java21-junit\"")
						.collect(Collectors.joining(",", "[", "]")) + "}",
				"no es json")) {
			assertThat(worker.pedirConCuerpo(cuerpo, "Bearer " + Trabajador.CREDENCIAL).status()).as(cuerpo)
					.isEqualTo(400);
		}
	}

	// Criterio 10

	@Test
	void un_lease_equivocado_de_otro_trabajo_o_vencido_es_404() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		cola.encolar(escuela.id(), Cola.pedido("entrega-2", alumno));
		fuentes.contenido("codigo-entrega-1", "tar".getBytes(StandardCharsets.UTF_8));
		Tomado uno = worker.tomar("w1", "java21-junit");
		Tomado otro = worker.tomar("w2", "java21-junit");
		String resultado = Trabajador.completado("basicos", "10", "10", 3, 3);

		String inventado = "A".repeat(43);
		for (String lease : List.of(otro.lease(), inventado, uno.lease() + "A", uno.lease().substring(1), "")) {
			assertThat(worker.bajar(uno.jobId(), lease, "source").status()).as("lease %s", lease).isEqualTo(404);
			assertThat(worker.bajar(uno.jobId(), lease, "tests").status()).isEqualTo(404);
			assertThat(worker.mandar(uno.jobId(), lease, resultado).status()).isEqualTo(404);
		}
		// El lease de uno con el id del otro.
		assertThat(worker.bajar(otro.jobId(), uno.lease(), "source").status()).isEqualTo(404);
		assertThat(worker.bajar(UUID.randomUUID(), uno.lease(), "source").status()).isEqualTo(404);

		jdbc.update("UPDATE grading_queue_entry SET lease_expires_at = now() - interval '1 second' WHERE job_id = ?",
				uno.jobId());
		Bajada vencido = worker.bajar(uno.jobId(), uno.lease(), "source");
		assertThat(vencido.status()).isEqualTo(404);
		assertThat(vencido.cuerpo()).doesNotContain("tar");
		assertThat(worker.mandar(uno.jobId(), uno.lease(), resultado).status()).isEqualTo(404);
		assertThat(estado(uno.jobId())).isEqualTo("RUNNING");
	}

	// Criterio 11

	@Test
	void el_codigo_y_las_pruebas_bajan_enteros_hasta_10_mib_justos() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		fuentes.tamano("codigo-entrega-1", DIEZ_MIB);
		fuentes.contenido("pruebas-entrega-1", "pruebas".getBytes(StandardCharsets.UTF_8));
		Tomado tomado = worker.tomar("w1", "java21-junit");

		Bajada codigo = worker.bajar(tomado.jobId(), tomado.lease(), "source");
		Bajada pruebas = worker.bajar(tomado.jobId(), tomado.lease(), "tests");

		assertThat(codigo.status()).isEqualTo(200);
		assertThat(codigo.corte()).isNull();
		assertThat(codigo.bytes()).isEqualTo(DIEZ_MIB);
		assertThat(pruebas.status()).isEqualTo(200);
		assertThat(new String(pruebas.primeros(), StandardCharsets.UTF_8)).isEqualTo("pruebas");
		assertThat(estado(ticket.jobId())).isEqualTo("RUNNING");
	}

	@Test
	void un_codigo_de_10_mib_y_un_byte_corta_el_pedido_y_rechaza_el_trabajo() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		fuentes.tamano("codigo-entrega-1", DIEZ_MIB + 1);
		Tomado tomado = worker.tomar("w1", "java21-junit");

		Bajada codigo = worker.bajar(tomado.jobId(), tomado.lease(), "source");

		assertThat(codigo.corte()).as("el pedido se corta: %s bytes", codigo.bytes()).isNotNull();
		assertThat(codigo.bytes()).isLessThanOrEqualTo(DIEZ_MIB);
		GradingJobView trabajo = ver(escuela, ticket.jobId());
		assertThat(trabajo.status()).isEqualTo(JobStatus.DONE);
		assertThat(trabajo.outcome()).isEqualTo(Outcome.REJECTED);
		assertThat(trabajo.reason()).isEqualTo("SOURCE_TOO_LARGE");
		assertThat(fuentes.terminadosDe(ticket.jobId())).extracting(GradingFinished::status, GradingFinished::outcome)
				.containsExactly(org.assertj.core.groups.Tuple.tuple(JobStatus.DONE, Outcome.REJECTED));
		// El lease ya no baja nada, y un resultado para el trabajo cerrado es 409.
		assertThat(worker.bajar(tomado.jobId(), tomado.lease(), "tests").status()).isEqualTo(404);
		Respuesta tarde = worker.mandar(tomado.jobId(), tomado.lease(), Trabajador.completado("basicos", "10", "10", 3, 3));
		assertThat(tarde.status()).isEqualTo(409);
		assertThat(tarde.tipo()).isEqualTo(PROBLEM + "grading-job-closed");
		assertThat(fuentes.terminadosDe(ticket.jobId())).hasSize(1);
	}

	@Test
	void si_quien_encolo_no_da_el_archivo_es_502_y_el_trabajo_sigue() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		fuentes.falla("codigo-entrega-1");
		Tomado tomado = worker.tomar("w1", "java21-junit");

		Bajada codigo = worker.bajar(tomado.jobId(), tomado.lease(), "source");

		assertThat(codigo.status()).isEqualTo(502);
		assertThat(codigo.cuerpo()).contains("grading-source-unavailable");
		assertThat(estado(ticket.jobId())).isEqualTo("RUNNING");
	}

	// Criterios 12 y 15

	@Test
	void un_resultado_valido_termina_el_trabajo_y_repetido_no_cambia_nada() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("worker-7", "java21-junit");
		String resultado = "{\"outcome\":\"COMPLETED\",\"suites\":[{\"suiteId\":\"basicos\",\"earned\":7.5,"
				+ "\"max\":10,\"passedTests\":3,\"totalTests\":4},{\"suiteId\":\"extra.v2\",\"earned\":0,\"max\":5,"
				+ "\"passedTests\":0,\"totalTests\":2}],\"stdout\":\"hola\\u0000 mundo\",\"stderr\":\"\\ud800\","
				+ "\"durationMs\":4321}";

		Respuesta primera = worker.mandar(tomado.jobId(), tomado.lease(), resultado);
		Respuesta segunda = worker.mandar(tomado.jobId(), tomado.lease(), resultado);

		assertThat(primera.status()).isEqualTo(200);
		assertThat(primera.json().path("repeated").asBoolean()).isFalse();
		assertThat(segunda.status()).isEqualTo(200);
		assertThat(segunda.json().path("repeated").asBoolean()).isTrue();
		GradingJobView trabajo = ver(escuela, ticket.jobId());
		assertThat(trabajo.status()).isEqualTo(JobStatus.DONE);
		assertThat(trabajo.outcome()).isEqualTo(Outcome.COMPLETED);
		assertThat(trabajo.suites()).extracting(s -> s.suiteId() + " " + s.earned() + "/" + s.max() + " "
				+ s.passedTests() + "/" + s.totalTests()).containsExactly("basicos 7.50/10.00 3/4", "extra.v2 0.00/5.00 0/2");
		assertThat(trabajo.stdout()).isEqualTo("hola mundo");
		assertThat(trabajo.stderr()).isEqualTo("\ufffd");
		assertThat(jdbc.queryForMap("SELECT worker_id, duration_ms FROM grading_job WHERE id = ?", ticket.jobId()))
				.containsEntry("worker_id", "worker-7").containsEntry("duration_ms", 4321);
		assertThat(fuentes.terminadosDe(ticket.jobId())).singleElement().satisfies(evento -> {
			assertThat(evento.organizationId()).isEqualTo(escuela.id());
			assertThat(evento.requestKey()).isEqualTo("entrega-1");
			assertThat(evento.status()).isEqualTo(JobStatus.DONE);
			assertThat(evento.outcome()).isEqualTo(Outcome.COMPLETED);
		});

		Respuesta otro = worker.mandar(tomado.jobId(), tomado.lease(), Trabajador.completado("basicos", "10", "10", 4, 4));
		assertThat(otro.status()).isEqualTo(409);
		assertThat(otro.tipo()).isEqualTo(PROBLEM + "grading-job-closed");
		assertThat(ver(escuela, ticket.jobId()).suites()).hasSize(2);
		assertThat(fuentes.terminadosDe(ticket.jobId())).hasSize(1);
	}

	@Test
	void timeout_y_memoria_se_guardan_con_sus_puntos_parciales() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		GradingTicket tiempo = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		GradingTicket memoria = cola.encolar(escuela.id(), Cola.pedido("entrega-2", alumno));
		Tomado primero = worker.tomar("w1", "java21-junit");
		Tomado segundo = worker.tomar("w1", "java21-junit");

		assertThat(worker.mandar(primero.jobId(), primero.lease(),
				Trabajador.completado("basicos", "4", "10", 2, 5).replace("COMPLETED", "TIMEOUT")).status()).isEqualTo(200);
		assertThat(worker.mandar(segundo.jobId(), segundo.lease(),
				Trabajador.completado("basicos", "1.25", "10", 1, 5).replace("COMPLETED", "MEMORY_LIMIT")).status())
				.isEqualTo(200);

		GradingJobView conTiempo = ver(escuela, tiempo.jobId());
		GradingJobView conMemoria = ver(escuela, memoria.jobId());
		assertThat(conTiempo.outcome()).isEqualTo(Outcome.TIMEOUT);
		assertThat(conTiempo.suites().getFirst().earned()).isEqualByComparingTo("4");
		assertThat(conMemoria.outcome()).isEqualTo(Outcome.MEMORY_LIMIT);
		assertThat(conMemoria.suites().getFirst().earned()).isEqualByComparingTo("1.25");
	}

	// Criterio 13

	/** Un caso: los bordes de cada tope los prueba {@code ResultLimitsTest}. */
	@Test
	void un_resultado_fuera_de_los_topes_es_400_y_el_trabajo_sigue_corriendo() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("w1", "java21-junit");

		Respuesta respuesta = worker.mandar(tomado.jobId(), tomado.lease(),
				Trabajador.completado("basicos", "1", "10", 4, 3));

		assertThat(respuesta.status()).isEqualTo(400);
		assertThat(estado(ticket.jobId())).isEqualTo("RUNNING");
		assertThat(fuentes.terminadosDe(ticket.jobId())).isEmpty();
	}

	/**
	 * Lo que revisa el controller al leer el cuerpo, antes de {@code ResultLimits}: no tiene otro test. Un campo
	 * desconocido, una clave repetida o algo después del objeto cambiarían el hash que decide 200 o 409.
	 */
	@Test
	void un_cuerpo_que_no_se_lee_como_resultado_es_400() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("w1", "java21-junit");
		String bien = Trabajador.completado("basicos", "10", "10", 3, 3);

		Map<String, String> malos = Map.ofEntries(
				Map.entry("un entero con decimales", bien.replace("\"durationMs\":1234", "\"durationMs\":12.5")),
				Map.entry("un campo desconocido", bien.replace("{\"outcome\"", "{\"organizationId\":\"x\",\"outcome\"")),
				Map.entry("una clave repetida", bien.replace("{\"outcome\":\"COMPLETED\"",
						"{\"outcome\":\"REJECTED\",\"outcome\":\"COMPLETED\"")),
				Map.entry("algo después del objeto", bien + "{}"),
				Map.entry("un resultado que no existe", bien.replace("COMPLETED", "completed")),
				Map.entry("vacío", ""),
				Map.entry("null", "null"),
				Map.entry("una lista", "[]"));
		malos.forEach((caso, cuerpo) -> {
			Respuesta respuesta = worker.mandar(tomado.jobId(), tomado.lease(), cuerpo);
			assertThat(respuesta.status()).as(caso).isEqualTo(400);
		});
		assertThat(estado(ticket.jobId())).isEqualTo("RUNNING");
	}

	@Test
	void un_resultado_de_mas_de_1_mib_es_413_y_en_1_mib_justo_entra() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("w1", "java21-junit");
		String bien = Trabajador.completado("basicos", "10", "10", 3, 3);
		int mib = 1024 * 1024;
		String justo = bien + " ".repeat(mib - bien.getBytes(StandardCharsets.UTF_8).length);
		String ruta = "/jobs/" + tomado.jobId() + "/result";
		String credencial = "Bearer " + Trabajador.CREDENCIAL;

		Respuesta declarado = worker.mandar(tomado.jobId(), tomado.lease(), justo + " ");
		Respuesta enTrozos = worker.mandar(ruta, tomado.lease(), credencial, HttpRequest.BodyPublishers.ofInputStream(
				() -> new java.io.ByteArrayInputStream((justo + " ").getBytes(StandardCharsets.UTF_8))));

		assertThat(declarado.status()).isEqualTo(413);
		assertThat(declarado.tipo()).isEqualTo(PROBLEM + "grading-result-too-large");
		assertThat(enTrozos.status()).isEqualTo(413);
		assertThat(estado(ticket.jobId())).isEqualTo("RUNNING");

		assertThat(justo.getBytes(StandardCharsets.UTF_8)).hasSize(mib);
		assertThat(worker.mandar(ruta, tomado.lease(), credencial, HttpRequest.BodyPublishers.ofInputStream(
				() -> new java.io.ByteArrayInputStream(justo.getBytes(StandardCharsets.UTF_8)))).status()).isEqualTo(200);
		assertThat(estado(ticket.jobId())).isEqualTo("DONE");
	}

	// grading-confianza, criterios 1 a 4

	private static final String IMAGEN = "sha256:" + "0123456789abcdef".repeat(4);

	@Test
	void la_imagen_y_los_motivos_se_guardan_y_sin_ellos_quedan_vacios() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		GradingTicket nuevo = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		GradingTicket viejo = cola.encolar(escuela.id(), Cola.pedido("entrega-2", alumno));
		Tomado primero = worker.tomar("w1", "java21-junit");
		Tomado segundo = worker.tomar("w1", "java21-junit");

		assertThat(worker.mandar(primero.jobId(), primero.lease(), conImagenYMotivo(IMAGEN, "NOT_WHOLE")).status())
				.isEqualTo(200);
		assertThat(worker.mandar(segundo.jobId(), segundo.lease(),
				Trabajador.completado("basicos", "10", "10", 3, 3)).status()).isEqualTo(200);

		GradingJobView conCampos = ver(escuela, nuevo.jobId());
		assertThat(conCampos.image()).isEqualTo(IMAGEN);
		assertThat(conCampos.suites()).extracting(SuiteResult::reason).containsExactly("NOT_WHOLE");
		GradingJobView sinCampos = ver(escuela, viejo.jobId());
		assertThat(sinCampos.image()).isNull();
		assertThat(sinCampos.suites()).extracting(SuiteResult::reason).containsExactly((String) null);
	}

	@Test
	void una_imagen_o_un_motivo_mal_formados_son_400_y_el_trabajo_sigue() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("w1", "java21-junit");

		for (String cuerpo : List.of(conImagenYMotivo("sha256:abc", "NOT_WHOLE"),
				conImagenYMotivo(IMAGEN, "A".repeat(101)))) {
			assertThat(worker.mandar(tomado.jobId(), tomado.lease(), cuerpo).status()).isEqualTo(400);
		}
		assertThat(estado(ticket.jobId())).isEqualTo("RUNNING");

		assertThat(worker.mandar(tomado.jobId(), tomado.lease(), conImagenYMotivo(IMAGEN, "A".repeat(100))).status())
				.isEqualTo(200);
		assertThat(ver(escuela, ticket.jobId()).suites().getFirst().reason()).hasSize(100);
	}

	@Test
	void repetido_es_repeated_y_con_otra_imagen_u_otro_motivo_es_409() {
		TestOrganization escuela = organizations.create();
		cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("w1", "java21-junit");
		String resultado = conImagenYMotivo(IMAGEN, "NOT_WHOLE");

		assertThat(worker.mandar(tomado.jobId(), tomado.lease(), resultado).status()).isEqualTo(200);
		Respuesta repetido = worker.mandar(tomado.jobId(), tomado.lease(), resultado);
		assertThat(repetido.status()).isEqualTo(200);
		assertThat(repetido.json().path("repeated").asBoolean()).isTrue();
		for (String otro : List.of(conImagenYMotivo("sha256:" + "f".repeat(64), "NOT_WHOLE"),
				conImagenYMotivo(IMAGEN, "NO_TESTS"))) {
			Respuesta respuesta = worker.mandar(tomado.jobId(), tomado.lease(), otro);
			assertThat(respuesta.status()).isEqualTo(409);
			assertThat(respuesta.tipo()).isEqualTo(PROBLEM + "grading-job-closed");
		}
	}

	/** El que no declara versión recibe la respuesta de siempre: lo fija el test del criterio 8, más arriba. */
	@Test
	void el_worker_que_declara_la_version_2_o_una_mayor_recibe_la_del_monolito() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		for (int i = 1; i <= 3; i++) {
			cola.encolar(escuela.id(), Cola.pedido("entrega-" + i, alumno));
		}

		assertThat(pedirConVersion("2").json().path("contract").asInt()).isEqualTo(2);
		assertThat(pedirConVersion("100").json().path("contract").asInt()).isEqualTo(2);
		Respuesta anterior = pedirConVersion("1");
		assertThat(anterior.status()).isEqualTo(200);
		assertThat(anterior.json().has("contract")).isFalse();
	}

	@Test
	void una_version_del_contrato_fuera_de_rango_es_400_y_no_entrega_trabajo() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));

		for (String version : List.of("0", "-1", "101", "2.5", "\"dos\"")) {
			assertThat(pedirConVersion(version).status()).as(version).isEqualTo(400);
		}
		assertThat(estado(ticket.jobId())).isEqualTo("QUEUED");
	}

	private Respuesta pedirConVersion(String version) {
		return worker.pedirConCuerpo("{\"workerId\":\"w1\",\"profiles\":[\"java21-junit\"],\"contract\":" + version
				+ "}", "Bearer " + Trabajador.CREDENCIAL);
	}

	private static String conImagenYMotivo(String imagen, String motivo) {
		return Trabajador.completado("basicos", "0", "10", 3, 3)
				.replace("\"totalTests\":3}", "\"totalTests\":3,\"reason\":\"" + motivo + "\"}")
				.replace("\"durationMs\"", "\"image\":\"" + imagen + "\",\"durationMs\"");
	}

	private int llamar(String metodo, String camino, String lease, String autorizacion) {
		if (metodo.equals("GET")) {
			return worker.bajar(camino, lease, autorizacion).status();
		}
		return worker.mandar(camino, lease, autorizacion, HttpRequest.BodyPublishers.ofString("{}")).status();
	}

	private String estado(UUID jobId) {
		return jdbc.queryForObject("SELECT status FROM grading_job WHERE id = ?", String.class, jobId);
	}

	private GradingJobView ver(TestOrganization escuela, UUID jobId) {
		return TenantScope.call(escuela.id(), () -> jobs.find(jobId)).orElseThrow();
	}
}
