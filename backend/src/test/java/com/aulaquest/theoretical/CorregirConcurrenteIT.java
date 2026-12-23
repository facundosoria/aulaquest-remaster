package com.aulaquest.theoretical;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.theoretical.Corregibles.guardar;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * El guardado contra otro guardado y contra una entrega del alumno, cruzados de verdad: el test toma una fila, espera
 * a que los dos pedidos estén frenados y recién ahí la suelta (criterio 10).
 */
@IntegrationTest
class CorregirConcurrenteIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Oyente oyente;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	CorregirConcurrenteIT(TestOrganizations organizations, DesafiosIT.Oyente oyente, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.oyente = oyente;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void dos_guardados_distintos_a_la_vez_uno_gana_y_el_otro_recibe_409() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = Corregibles.enCorreccion(curso, jdbc, Map.of());

		List<Integer> estados = cruzar("SELECT id FROM theoretical_grading WHERE attempt_id = ? FOR UPDATE", intento,
				() -> estado(guardar(curso.docente(), intento, 25, 25)),
				() -> estado(guardar(curso.docente(), intento, 0, 0)));

		assertThat(estados).containsExactlyInAnyOrder(200, 409);
		assertThat(jdbc.queryForObject("SELECT score::text FROM challenges_attempt WHERE id = ?", String.class, intento))
				.isEqualTo(estados.get(0) == 200 ? "100.00" : "50.00");
		unaSolaLiquidacion(curso, intento);
	}

	@Test
	void el_guardado_y_la_entrega_del_alumno_a_la_vez_cierran_una_sola_vez_en_los_dos_ordenes() throws Exception {
		for (boolean primeroElDocente : new boolean[] { true, false }) {
			Desafios.Curso curso = Desafios.curso(organizations.create());
			UUID intento = Corregibles.enCorreccion(curso, jdbc, Map.of());
			Supplier<Integer> docente = () -> estado(guardar(curso.docente(), intento, 25, 25));
			AtomicReference<Object> entregado = new AtomicReference<>();
			Supplier<Integer> alumno = () -> {
				entregado.set(Desafios.body(Desafios.entregar(curso.alumno(), intento).expectStatus().isOk()).get("status"));
				return 200;
			};
			if (!primeroElDocente) {
				// El guardado confirma sus puntos con la entrega ya esperando: ella los ve y cierra.
				Supplier<Integer> primero = alumno;
				alumno = docente;
				docente = primero;
			}

			assertThat(cruzar("SELECT r.id FROM challenges_result r JOIN challenges_attempt a ON a.challenge_id ="
					+ " r.challenge_id AND a.student_id = r.student_id WHERE a.id = ? FOR UPDATE OF r", intento, docente,
					alumno)).containsExactly(200, 200);

			assertThat(jdbc.queryForObject("SELECT score::text FROM challenges_attempt WHERE id = ?", String.class, intento))
					.isEqualTo("100.00");
			// En los dos órdenes la entrega ve la nota: cerrada por el otro, o por ella con los puntos ya confirmados.
			assertThat(entregado.get()).isEqualTo("GRADED");
			unaSolaLiquidacion(curso, intento);
		}
	}

	private void unaSolaLiquidacion(Desafios.Curso curso, UUID intento) {
		assertThat(jdbc.queryForObject("SELECT count(*) FROM economy_coin_entry WHERE reference_id = ?", Integer.class,
				intento)).isLessThanOrEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT done_at IS NOT NULL FROM theoretical_grading WHERE attempt_id = ?",
				Boolean.class, intento)).isTrue();
		assertThat(oyente.corregidos(intento)).hasSize(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Toma la fila, lanza el primero, espera que se frene, lanza el segundo, espera y suelta. */
	@SafeVarargs
	private List<Integer> cruzar(String bloqueo, UUID intento, Supplier<Integer>... pedidos) throws Exception {
		ExecutorService hilos = Executors.newFixedThreadPool(pedidos.length);
		try {
			List<Future<Integer>> lanzados = transaction.execute(tx -> {
				jdbc.queryForList(bloqueo, intento);
				List<Future<Integer>> dos = new ArrayList<>();
				for (Supplier<Integer> pedido : pedidos) {
					dos.add(hilos.submit(pedido::get));
					for (int i = 0; i < 200 && esperando() < dos.size(); i++) {
						try {
							Thread.sleep(25);
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
					}
					assertThat(esperando()).as("el pedido se frena").isEqualTo(dos.size());
				}
				return dos;
			});
			List<Integer> estados = new ArrayList<>();
			for (Future<Integer> lanzado : lanzados) {
				estados.add(lanzado.get(20, TimeUnit.SECONDS));
			}
			return estados;
		} finally {
			hilos.shutdownNow();
		}
	}

	private static int estado(org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec respuesta) {
		return respuesta.returnResult().getStatus().value();
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock'", Integer.class);
	}
}
