package com.aulaquest.grading;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.Trabajador.Bajada;
import com.aulaquest.grading.Trabajador.Tomado;
import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.GradingJobs;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Criterio 18 y el aislamiento entre organizaciones de todo {@code grading}: el personal, el {@code spi} y el worker.
 * El worker reparte entre organizaciones, pero de un trabajo ve algo solo con el lease de ese trabajo.
 */
@IntegrationTest
class AislamientoGradingIT {

	private final TestOrganizations organizations;
	private final GradingJobs jobs;
	private final JdbcTemplate jdbc;
	private final FuentesDePrueba fuentes;
	private final Cola cola;
	private final Trabajador worker;

	@Autowired
	AislamientoGradingIT(TestOrganizations organizations, GradingQueue queue, GradingJobs jobs, JdbcTemplate jdbc,
			FuentesDePrueba fuentes, PlatformTransactionManager transactions, @LocalServerPort int puerto) {
		this.organizations = organizations;
		this.jobs = jobs;
		this.jdbc = jdbc;
		this.fuentes = fuentes;
		this.cola = new Cola(queue, new TransactionTemplate(transactions));
		this.worker = new Trabajador(puerto);
	}

	@BeforeEach
	@AfterEach
	void vaciarLaCola() {
		Cola.vaciar(jdbc);
	}

	@Test
	void el_administrador_de_una_no_ve_los_trabajos_de_la_otra() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		GradingTicket deA = cola.encolar(a.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		GradingTicket deB = cola.encolar(b.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		cola.encolar(b.id(), Cola.pedido("entrega-2", UUID.randomUUID()));

		for (String filtro : new String[] {"", "?status=QUEUED", "?size=100"}) {
			PageResponse<Map<String, Object>> deLaA = a.as(Role.ADMIN).get().uri("/api/v1/grading/jobs" + filtro)
					.exchange().expectStatus().isOk()
					.expectBody(new ParameterizedTypeReference<PageResponse<Map<String, Object>>>() { })
					.returnResult().getResponseBody();
			assertThat(deLaA.totalItems()).as(filtro).isEqualTo(1);
			assertThat(deLaA.items()).extracting(j -> j.get("id")).containsExactly(deA.jobId().toString());
		}
		assertThat(b.as(Role.ADMIN).get().uri("/api/v1/grading/jobs").exchange().expectStatus().isOk()
				.expectBody().returnResult().getResponseBody()).asString(StandardCharsets.UTF_8)
				.contains(deB.jobId().toString()).doesNotContain(deA.jobId().toString());
	}

	@Test
	void por_el_spi_cada_organizacion_ve_solo_lo_suyo() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		GradingTicket deA = cola.encolar(a.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		GradingTicket deB = cola.encolar(b.id(), Cola.pedido("entrega-1", UUID.randomUUID()));

		assertThat(TenantScope.call(a.id(), () -> jobs.find(deB.jobId()))).isEmpty();
		assertThat(TenantScope.call(b.id(), () -> jobs.find(deA.jobId()))).isEmpty();
		assertThat(TenantScope.call(a.id(), () -> jobs.findByKey(FuentesDePrueba.REQUESTER, "entrega-1")))
				.map(GradingJobView::jobId).contains(deA.jobId());
		assertThat(TenantScope.call(b.id(), () -> jobs.findByKey(FuentesDePrueba.REQUESTER, "entrega-1")))
				.map(GradingJobView::jobId).contains(deB.jobId());
		Optional<GradingJobView> sinOrganizacion = jobs.find(deA.jobId());
		assertThat(sinOrganizacion).isEmpty();
	}

	@Test
	void el_worker_ve_un_trabajo_de_otra_organizacion_solo_con_su_lease() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		GradingTicket deA = cola.encolar(a.id(), Cola.pedido("entrega-a", UUID.randomUUID()));
		GradingTicket deB = cola.encolar(b.id(), Cola.pedido("entrega-b", UUID.randomUUID()));
		fuentes.contenido("codigo-entrega-a", "codigo de a".getBytes(StandardCharsets.UTF_8));
		fuentes.contenido("codigo-entrega-b", "codigo de b".getBytes(StandardCharsets.UTF_8));
		Tomado tomadoA = worker.tomar("w1", "java21-junit");
		Tomado tomadoB = worker.tomar("w1", "java21-junit");
		assertThat(tomadoA.jobId()).isEqualTo(deA.jobId());
		assertThat(tomadoB.jobId()).isEqualTo(deB.jobId());
		String resultado = Trabajador.completado("basicos", "10", "10", 3, 3);

		// El lease de un trabajo de A no sirve para el de B, ni al revés.
		assertThat(worker.bajar(deB.jobId(), tomadoA.lease(), "source").status()).isEqualTo(404);
		assertThat(worker.bajar(deA.jobId(), tomadoB.lease(), "tests").status()).isEqualTo(404);
		assertThat(worker.mandar(deB.jobId(), tomadoA.lease(), resultado).status()).isEqualTo(404);

		// La sesión de una persona no abre el API del worker, y con la credencial no cambia lo que ve: el trabajo de B
		// con su lease, aunque la sesión sea del administrador de A.
		TestSession adminDeA = a.signIn(Role.ADMIN);
		Trabajador conSesionDeA = worker.conCookie(TestSession.ACCESS_COOKIE + "=" + adminDeA.accessToken());
		assertThat(conSesionDeA.bajar("/jobs/" + deB.jobId() + "/source", tomadoB.lease(), null).status()).isEqualTo(401);
		assertThat(conSesionDeA.pedirConCuerpo("{\"workerId\":\"w1\",\"profiles\":[\"java21-junit\"]}", null).status())
				.isEqualTo(401);
		Bajada codigoDeB = conSesionDeA.bajar(deB.jobId(), tomadoB.lease(), "source");
		assertThat(codigoDeB.status()).isEqualTo(200);
		assertThat(new String(codigoDeB.primeros(), StandardCharsets.UTF_8)).isEqualTo("codigo de b");
		assertThat(conSesionDeA.mandar(deB.jobId(), tomadoB.lease(), resultado).status()).isEqualTo(200);

		assertThat(TenantScope.call(b.id(), () -> jobs.find(deB.jobId())).orElseThrow().status()).isEqualTo(JobStatus.DONE);
		assertThat(TenantScope.call(a.id(), () -> jobs.find(deA.jobId())).orElseThrow().status())
				.isEqualTo(JobStatus.RUNNING);
	}
}
