package com.aulaquest.economy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Aprobar a muchos a la vez no agota el pool: el alta de la cuenta corre después del commit, con la conexión del
 * pedido todavía tomada ({@code PLAN.md} §11 n.º 220). Son tantos pedidos como hilos atienden en el servidor, por
 * HTTP real y con el pool de {@code application.yml}.
 */
@IntegrationTest
class AprobacionesSimultaneasIT {

	private static final int APPROVALS = 40;

	private final TestOrganizations organizations;
	private final Economia economia;
	private final JdbcTemplate jdbc;

	@Autowired
	AprobacionesSimultaneasIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.economia = new Economia(accounts, http);
		this.jdbc = jdbc;
	}

	@Test
	void cuarenta_aprobaciones_a_la_vez_responden_sin_esperar_y_abren_las_cuarenta_cuentas() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		List<UUID> inscripciones = new ArrayList<>();
		for (int i = 0; i < APPROVALS; i++) {
			RestTestClient alumno = economia.cuenta(escuela, Role.STUDENT, "Alumno" + i).client();
			inscripciones.add(Economia.inscribir(alumno, cohorte, "L-" + i));
		}

		CountDownLatch largada = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(APPROVALS);
		long inicio;
		try {
			List<Future<?>> pedidos = new ArrayList<>();
			for (UUID inscripcion : inscripciones) {
				pedidos.add(hilos.submit(() -> {
					largada.await();
					Economia.post(docente, Economia.COURSES + "/enrollments/{id}/approve", Map.of("reason", "ok"),
							inscripcion).expectStatus().isOk();
					return null;
				}));
			}
			inicio = System.nanoTime();
			largada.countDown();
			for (Future<?> pedido : pedidos) {
				pedido.get(90, TimeUnit.SECONDS);
			}
		} finally {
			hilos.shutdownNow();
		}

		// Con el pool agotado, lo que sale, sale recién cuando Hikari se cansa de esperar (30 s).
		assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(20));
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ?", Integer.class,
				cohorte.id())).isEqualTo(APPROVALS);
	}
}
