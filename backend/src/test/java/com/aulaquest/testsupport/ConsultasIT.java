package com.aulaquest.testsupport;

import java.util.concurrent.atomic.AtomicLong;

import com.aulaquest.identity.domain.Role;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** {@link Consultas} cuenta lo del test y nada de lo que pasa al mismo tiempo en una tarea de fondo. */
@IntegrationTest
class ConsultasIT {

	private final TestOrganizations organizations;
	private final EntityManagerFactory entityManagers;

	@Autowired
	ConsultasIT(TestOrganizations organizations, EntityManagerFactory entityManagers) {
		this.organizations = organizations;
		this.entityManagers = entityManagers;
	}

	@Test
	void cuenta_los_pedidos_y_lo_directo_y_no_las_tareas_de_fondo() throws InterruptedException {
		RestTestClient admin = organizations.create().as(Role.ADMIN);
		Runnable pedido = () -> admin.get().uri("/api/v1/auth/me").exchange().expectStatus().isOk();
		pedido.run();
		long sola = Consultas.de(pedido);
		assertThat(sola).isPositive();
		assertThat(Consultas.de(this::consultar)).isEqualTo(1);

		AtomicLong vueltas = new AtomicLong();
		Thread fondo = new Thread(() -> {
			while (!Thread.currentThread().isInterrupted()) {
				consultar();
				vueltas.incrementAndGet();
			}
		}, "scheduling-de-prueba");
		fondo.start();
		try {
			assertThat(Consultas.de(() -> {
				long desde = vueltas.get();
				pedido.run();
				// Que la tarea de fondo haya consultado seguro mientras se medía.
				while (vueltas.get() < desde + 5) {
					Thread.onSpinWait();
				}
			})).isEqualTo(sola);
		} finally {
			fondo.interrupt();
			fondo.join();
		}
	}

	private void consultar() {
		try (var entityManager = entityManagers.createEntityManager()) {
			entityManager.createNativeQuery("select 1").getSingleResult();
		}
	}
}
