package com.aulaquest.roadmap;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.roadmap.domain.rules.DependencyGraph;
import com.aulaquest.roadmap.domain.rules.Rule;
import com.aulaquest.roadmap.domain.rules.RuleParser;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.roadmap.Camino.nodo;
import static com.aulaquest.roadmap.Camino.nodoDeDesafio;
import static com.aulaquest.roadmap.Camino.reemplazarNodo;
import static com.aulaquest.roadmap.Camino.seccion;
import static com.aulaquest.roadmap.Camino.y;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterio 6: dos pedidos que juntos cerrarían un ciclo, uno que hace que A pida B y otro que B pida A. Un hilo toma
 * el camino ({@code FOR UPDATE}) y no confirma hasta que los dos pedidos están esperando ese bloqueo (lo dice
 * {@code pg_stat_activity}): así llegan de verdad a la vez. Uno recibe 200 y el otro 409, y el camino releído no tiene
 * ciclo. Sin el bloqueo del camino, los dos ven el camino sin la regla del otro, los dos guardan y queda el ciclo.
 */
@IntegrationTest
class CiclosConcurrentesIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	CiclosConcurrentesIT(TestOrganizations organizations, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void dos_reglas_que_juntas_cierran_un_ciclo_una_pasa_y_la_otra_es_409() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		UUID unidad = seccion(docente, cohorte, "Unidad");
		UUID a = nodoDeDesafio(docente, unidad, Desafios.crear(docente, cohorte, Map.of()));
		UUID b = nodoDeDesafio(docente, unidad, Desafios.crear(docente, cohorte, Map.of()));
		UUID camino = Camino.camino(jdbc, cohorte);
		CountDownLatch tomado = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForObject("select id from roadmap_roadmap where id = ? for update", UUID.class, camino);
				tomado.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomado.await(10, TimeUnit.SECONDS)).isTrue();
			int antes = esperandoUnBloqueo();
			Future<Integer> aPideB = hilos.submit(() -> estado(reemplazarNodo(docente, a, Map.of("sectionId", unidad,
					"rule", y(nodo(b))))));
			Future<Integer> bPideA = hilos.submit(() -> estado(reemplazarNodo(docente, b, Map.of("sectionId", unidad,
					"rule", y(nodo(a))))));
			esperarHasta(() -> esperandoUnBloqueo() >= antes + 2);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);

			List<Integer> estados = List.of(aPideB.get(10, TimeUnit.SECONDS), bPideA.get(10, TimeUnit.SECONDS));
			System.out.println("[criterio 6] estados de los dos pedidos: " + estados);
			assertThat(estados).containsExactlyInAnyOrder(200, 409);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}

		List<DependencyGraph.NodeShape> nodos = new ArrayList<>();
		for (Map<String, Object> fila : jdbc.queryForList("select id, section_id, rule::text as rule from roadmap_node"
				+ " where roadmap_id = ?", camino)) {
			Rule.Group regla = RuleParser.read((String) fila.get("rule"));
			nodos.add(new DependencyGraph.NodeShape((UUID) fila.get("id"), (UUID) fila.get("section_id"), true, regla));
		}
		System.out.println("[criterio 6] reglas releídas: " + nodos.stream().map(n -> n.id() + " pide " + n.rule()).toList());
		assertThat(DependencyGraph.of(List.of(new DependencyGraph.SectionShape(unidad, null)), nodos).findCycle()).isEmpty();
		assertThat(nodos).filteredOn(n -> n.rule() != null).hasSize(1);
	}

	/** Cuántas conexiones de esta base esperan un bloqueo de fila. */
	private int esperandoUnBloqueo() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock'", Integer.class);
	}

	private static int estado(RestTestClient.ResponseSpec respuesta) {
		return respuesta.expectBody().returnResult().getStatus().value();
	}

	private static void esperarHasta(java.util.function.BooleanSupplier condicion) throws InterruptedException {
		Instant limite = Instant.now().plus(Duration.ofSeconds(10));
		while (!condicion.getAsBoolean()) {
			if (Instant.now().isAfter(limite)) {
				throw new AssertionError("Los dos pedidos no llegaron a esperar el bloqueo del camino");
			}
			Thread.sleep(10);
		}
	}
}
