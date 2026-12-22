package com.aulaquest.grading;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Criterio 17: el personal ve los perfiles y el administrador, los trabajos de su organización por estado. */
@IntegrationTest
class ConsultaGradingIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PROFILES = "/api/v1/grading/profiles";
	private static final String JOBS = "/api/v1/grading/jobs";

	private final TestOrganizations organizations;
	private final RestTestClient http;
	private final JdbcTemplate jdbc;
	private final Cola cola;
	private final Trabajador worker;

	@Autowired
	ConsultaGradingIT(TestOrganizations organizations, RestTestClient http, GradingQueue queue, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, @LocalServerPort int puerto) {
		this.organizations = organizations;
		this.http = http;
		this.jdbc = jdbc;
		this.cola = new Cola(queue, new TransactionTemplate(transactions));
		this.worker = new Trabajador(puerto);
	}

	@Test
	void los_perfiles_los_ven_administrador_gestor_y_docente() {
		TestOrganization escuela = organizations.create();
		for (Role role : List.of(Role.ADMIN, Role.GESTOR, Role.PROFESSOR)) {
			List<Map<String, Object>> perfiles = escuela.as(role).get().uri(PROFILES).exchange()
					.expectStatus().isOk()
					.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { })
					.returnResult().getResponseBody();
			assertThat(perfiles).extracting(p -> p.get("key"))
					.containsExactly("java21-junit", "node22-vitest", "java21-spring", "dotnet10-mstest");
			assertThat(perfiles.get(2)).containsEntry("minTimeoutSeconds", 40).containsEntry("maxTimeoutSeconds", 60)
					.containsEntry("minMemoryMb", 320).containsEntry("defaultMemoryMb", 1024).containsEntry("pids", 512);
		}
		escuela.as(Role.STUDENT).get().uri(PROFILES).exchange().expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
		http.get().uri(PROFILES).exchange().expectStatus().isUnauthorized();
	}

	@Test
	void el_administrador_lista_los_trabajos_por_estado_y_paginados() {
		Cola.vaciar(jdbc);
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		GradingTicket primero = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		GradingTicket segundo = cola.encolar(escuela.id(), Cola.pedido("entrega-2", alumno));
		GradingTicket tercero = cola.encolar(escuela.id(), Cola.pedido("entrega-3", null));
		assertThat(worker.tomar("w1", "java21-junit").jobId()).isEqualTo(primero.jobId());
		RestTestClient admin = escuela.as(Role.ADMIN);

		PageResponse<Map<String, Object>> todos = pagina(admin, JOBS + "?size=2");
		assertThat(todos.totalItems()).isEqualTo(3);
		assertThat(todos.items()).extracting(j -> j.get("id"))
				.containsExactly(tercero.jobId().toString(), segundo.jobId().toString());
		assertThat(todos.items().getFirst()).containsOnlyKeys("id", "requester", "requestKey", "studentId", "profile",
				"status", "outcome", "reason", "attempts", "queuedAt", "startedAt", "finishedAt");
		assertThat(pagina(admin, JOBS + "?size=2&page=1").items()).extracting(j -> j.get("id"))
				.containsExactly(primero.jobId().toString());

		PageResponse<Map<String, Object>> enCurso = pagina(admin, JOBS + "?status=RUNNING");
		assertThat(enCurso.items()).singleElement().satisfies(j -> {
			assertThat(j).containsEntry("id", primero.jobId().toString()).containsEntry("status", "RUNNING")
					.containsEntry("attempts", 1).containsEntry("profile", "java21-junit");
		});
		assertThat(pagina(admin, JOBS + "?status=QUEUED").totalItems()).isEqualTo(2);
		assertThat(pagina(admin, JOBS + "?status=DONE").totalItems()).isZero();
		assertThat(pagina(admin, JOBS + "?size=100").items()).hasSize(3);

		for (String malo : List.of("?size=101", "?size=0", "?page=-1", "?status=running", "?status=0", "?status=OTRO")) {
			admin.get().uri(JOBS + malo).exchange().expectStatus().isBadRequest();
		}
		for (Role role : List.of(Role.GESTOR, Role.PROFESSOR, Role.STUDENT)) {
			escuela.as(role).get().uri(JOBS).exchange().expectStatus().isForbidden();
		}
		http.get().uri(JOBS).exchange().expectStatus().isUnauthorized();
		Cola.vaciar(jdbc);
	}

	private static PageResponse<Map<String, Object>> pagina(RestTestClient client, String uri) {
		return client.get().uri(uri).exchange().expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<PageResponse<Map<String, Object>>>() { })
				.returnResult().getResponseBody();
	}
}
