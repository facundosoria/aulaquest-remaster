package com.aulaquest.grading;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.GradingJobs;
import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingRequest;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Criterios 1, 2, 3, 6 y 16: encolar por {@code grading.spi} y consultar lo encolado. */
@IntegrationTest
class EncolarIT {

	private final TestOrganizations organizations;
	private final GradingQueue queue;
	private final GradingJobs jobs;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final Cola cola;

	@Autowired
	EncolarIT(TestOrganizations organizations, GradingQueue queue, GradingJobs jobs, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.queue = queue;
		this.jobs = jobs;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.cola = new Cola(queue, transaction);
	}

	@Test
	void un_pedido_valido_queda_en_cola_y_el_mismo_otra_vez_devuelve_el_mismo_trabajo() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();

		GradingTicket primero = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		GradingTicket segundo = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));

		assertThat(primero.repeated()).isFalse();
		assertThat(segundo).isEqualTo(new GradingTicket(primero.jobId(), true));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM grading_job WHERE organization_id = ? AND request_key = ?",
				Integer.class, escuela.id(), "entrega-1")).isEqualTo(1);
		assertThat(jdbc.queryForMap("SELECT j.status, e.status AS entrada, j.attempts, j.timeout_seconds, j.memory_mb"
				+ " FROM grading_job j JOIN grading_queue_entry e ON e.job_id = j.id WHERE j.id = ?", primero.jobId()))
				.containsEntry("status", "QUEUED").containsEntry("entrada", "QUEUED").containsEntry("attempts", 0)
				.containsEntry("timeout_seconds", 120).containsEntry("memory_mb", 1024);
	}

	@Test
	void la_misma_clave_con_otros_datos_es_409_y_nada_cambia() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		GradingTicket primero = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		GradingRequest otro = new GradingRequest(FuentesDePrueba.REQUESTER, "entrega-1", alumno,
				GradingProfile.JAVA21_JUNIT, 60, null, "codigo-entrega-1", "pruebas-entrega-1", Cola.PLAN);

		assertThatThrownBy(() -> cola.encolar(escuela.id(), otro))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.GRADING_REQUEST_MISMATCH));
		assertThat(jdbc.queryForObject("SELECT timeout_seconds FROM grading_job WHERE id = ?", Integer.class,
				primero.jobId())).isEqualTo(120);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM grading_job WHERE organization_id = ?", Integer.class,
				escuela.id())).isEqualTo(1);
	}

	/** La misma clave en otra organización es otro trabajo: la clave es de quien encola en su organización. */
	@Test
	void la_misma_clave_en_otra_organizacion_es_otro_trabajo() {
		TestOrganization una = organizations.create();
		TestOrganization otra = organizations.create();

		GradingTicket enUna = cola.encolar(una.id(), Cola.pedido("entrega-1", null));
		GradingTicket enOtra = cola.encolar(otra.id(), Cola.pedido("entrega-1", UUID.randomUUID()));

		assertThat(enOtra.repeated()).isFalse();
		assertThat(enOtra.jobId()).isNotEqualTo(enUna.jobId());
	}

	@Test
	void un_pedido_fuera_de_los_topes_lanza_y_no_deja_nada() {
		TestOrganization escuela = organizations.create();
		String refLarga = "한".repeat(501);
		GradingRequest[] invalidos = {
				new GradingRequest("prueba", "sin-perfil", null, null, null, null, "a", "b", Cola.PLAN),
				new GradingRequest("prueba", "tiempo", null, GradingProfile.JAVA21_JUNIT, 121, null, "a", "b", Cola.PLAN),
				new GradingRequest("prueba", "memoria", null, GradingProfile.NODE22_VITEST, null, 1025, "a", "b", Cola.PLAN),
				new GradingRequest("prueba", "codigo", null, GradingProfile.JAVA21_JUNIT, null, null, refLarga, "b", Cola.PLAN),
				new GradingRequest("prueba", "pruebas", null, GradingProfile.JAVA21_JUNIT, null, null, "a", refLarga, Cola.PLAN),
				new GradingRequest("prueba", "한".repeat(101), null, GradingProfile.JAVA21_JUNIT, null, null, "a", "b", Cola.PLAN),
				new GradingRequest("prueba", "lista", null, GradingProfile.JAVA21_JUNIT, null, null, "a", "b", "[]"),
				new GradingRequest("prueba", "plan", null, GradingProfile.JAVA21_JUNIT, null, null, "a", "b",
						planDeBytes(256 * 1024 + 1)),
				new GradingRequest("practical", "sin-fuentes", null, GradingProfile.JAVA21_JUNIT, null, null, "a", "b",
						Cola.PLAN),
		};

		for (GradingRequest invalido : invalidos) {
			assertThatThrownBy(() -> cola.encolar(escuela.id(), invalido)).as(invalido.requestKey())
					.isInstanceOf(IllegalArgumentException.class);
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM grading_job WHERE organization_id = ?", Integer.class,
				escuela.id())).isZero();
	}

	/** En el máximo, con caracteres de más de un byte, entra y la base lo guarda entero ({@code AGENTS.md} n.º 8). */
	@Test
	void en_el_maximo_de_cada_tope_entra_y_se_guarda_entero() {
		TestOrganization escuela = organizations.create();
		String ref = "한".repeat(500);
		String clave = "😀".repeat(100);
		String plan = planDeBytes(256 * 1024).replace("aaa", "한");
		plan = plan + " ".repeat(256 * 1024 - plan.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
		GradingRequest pedido = new GradingRequest("prueba", clave, null, GradingProfile.NODE22_VITEST, 60, 1024, ref,
				ref, plan);

		GradingTicket ticket = cola.encolar(escuela.id(), pedido);

		Map<String, Object> guardado = jdbc.queryForMap("SELECT request_key, source_ref, tests_ref, run_plan,"
				+ " octet_length(run_plan) AS bytes, timeout_seconds, memory_mb FROM grading_job WHERE id = ?",
				ticket.jobId());
		assertThat(guardado).containsEntry("request_key", clave).containsEntry("source_ref", ref)
				.containsEntry("tests_ref", ref).containsEntry("run_plan", plan).containsEntry("bytes", 256 * 1024)
				.containsEntry("timeout_seconds", 60).containsEntry("memory_mb", 1024);
	}

	@Test
	void fuera_de_una_transaccion_no_encola() {
		TestOrganization escuela = organizations.create();

		assertThatThrownBy(() -> TenantScope.call(escuela.id(), () -> queue.submit(Cola.pedido("suelto", null))))
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM grading_job WHERE organization_id = ?", Integer.class,
				escuela.id())).isZero();
	}

	@Test
	void si_la_transaccion_de_quien_encola_se_deshace_no_queda_trabajo() {
		TestOrganization escuela = organizations.create();

		GradingTicket ticket = cola.encolarYDeshacer(escuela.id(), Cola.pedido("deshecho", null));

		assertThat(jdbc.queryForObject("SELECT count(*) FROM grading_job WHERE id = ?", Integer.class, ticket.jobId()))
				.isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM grading_queue_entry WHERE job_id = ?", Integer.class,
				ticket.jobId())).isZero();
		// La misma clave después entra como nueva.
		assertThat(cola.encolar(escuela.id(), Cola.pedido("deshecho", null)).repeated()).isFalse();
	}

	@Test
	void sin_organizacion_en_el_hilo_no_encola() {
		assertThatThrownBy(() -> transaction.execute(tx -> queue.submit(Cola.pedido("sin-organizacion", null))))
				.isInstanceOf(IllegalStateException.class);
	}

	/** Criterio 16. */
	@Test
	void su_organizacion_ve_el_trabajo_y_otra_no() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		UUID alumno = UUID.randomUUID();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("consultado", alumno));

		GradingJobView visto = TenantScope.call(escuela.id(), () -> jobs.find(ticket.jobId())).orElseThrow();

		assertThat(visto.status()).isEqualTo(JobStatus.QUEUED);
		assertThat(visto.studentId()).isEqualTo(alumno);
		assertThat(visto.requester()).isEqualTo("prueba");
		assertThat(visto.profile()).isEqualTo(GradingProfile.JAVA21_JUNIT);
		assertThat(visto.suites()).isEmpty();
		assertThat(TenantScope.call(escuela.id(), () -> jobs.findByKey("prueba", "consultado"))).contains(visto);
		assertThat(TenantScope.call(otra.id(), () -> jobs.find(ticket.jobId()))).isEmpty();
		assertThat(TenantScope.call(otra.id(), () -> jobs.findByKey("prueba", "consultado"))).isEmpty();
		assertThat(jobs.find(ticket.jobId())).isEmpty();
	}

	/** Un objeto JSON de exactamente {@code bytes} bytes en UTF-8. */
	static String planDeBytes(int bytes) {
		return "{\"x\":\"" + "a".repeat(bytes - 8) + "\"}";
	}
}
