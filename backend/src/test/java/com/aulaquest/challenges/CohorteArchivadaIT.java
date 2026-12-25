package com.aulaquest.challenges;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.archivar;
import static com.aulaquest.challenges.Desafios.crear;
import static com.aulaquest.challenges.Desafios.crearPedido;
import static com.aulaquest.challenges.Desafios.editar;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static com.aulaquest.challenges.Desafios.publicar;
import static org.assertj.core.api.Assertions.assertThat;

/** En una cohorte archivada los desafíos no se crean, editan, publican ni archivan, tampoco con el archivo en curso. */
@IntegrationTest
class CohorteArchivadaIT {

	private static final Map<String, Object> NUEVO = Map.of("kind", "THEORETICAL", "title", "Tarde", "difficulty", "MEDIUM");

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	CohorteArchivadaIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void archivada_la_cohorte_no_se_escribe_ningun_desafio_y_quedan_como_estaban() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID publicado = publicado(curso, contenido, Map.of("mandatory", false), 80);
		UUID borrador = crear(docente, curso.cohorte().id(), Map.of());
		contenido.programar(borrador);
		Desafios.archivarCohorte(docente, curso.cohorte(), curso.inscripcion()).expectStatus().isOk();

		problema(archivar(docente, publicado), 409, "conflict");
		problema(archivar(docente, borrador), 409, "conflict");
		problema(editar(docente, borrador, Map.of("title", "Tarde")), 409, "conflict");
		problema(publicar(docente, borrador), 409, "conflict");
		problema(crearPedido(docente, curso.cohorte().id(), NUEVO), 409, "conflict");

		assertThat(estados(curso)).containsExactlyInAnyOrder("PUBLISHED", "DRAFT");
	}

	@Test
	void con_el_archivo_de_la_cohorte_en_curso_cada_escritura_lo_espera_y_recibe_409() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID publicado = publicado(curso, contenido, Map.of(), 80);
		UUID borrador = crear(docente, curso.cohorte().id(), Map.of());
		contenido.programar(borrador);
		List<Supplier<RestTestClient.ResponseSpec>> escrituras = List.of(
				() -> archivar(docente, publicado),
				() -> editar(docente, borrador, Map.of("title", "Tarde")),
				() -> publicar(docente, borrador),
				() -> crearPedido(docente, curso.cohorte().id(), NUEVO));

		for (Supplier<RestTestClient.ResponseSpec> escritura : escrituras) {
			assertThat(mientrasSeArchiva(curso.cohorte().id(), escritura)).isEqualTo(409);
			jdbc.update("UPDATE courses_cohort SET status = 'ACTIVE' WHERE id = ?", curso.cohorte().id());
		}
		assertThat(estados(curso)).containsExactlyInAnyOrder("PUBLISHED", "DRAFT");
	}

	/** Cambia el estado sin confirmar, como el archivo; lanza el pedido y confirma cuando ya está esperando. */
	private int mientrasSeArchiva(UUID cohorte, Supplier<RestTestClient.ResponseSpec> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> archivo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", cohorte);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> estado = hilos.submit(() -> pedido.get().expectBody().returnResult().getStatus().value());
			Instant limite = Instant.now().plus(Duration.ofSeconds(10));
			while (!estado.isDone() && esperando() == 0 && Instant.now().isBefore(limite)) {
				Thread.sleep(10);
			}
			soltar.countDown();
			archivo.get(10, TimeUnit.SECONDS);
			return estado.get(10, TimeUnit.SECONDS);
		}
		finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock'", Integer.class);
	}

	private List<String> estados(Desafios.Curso curso) {
		return jdbc.queryForList("SELECT status FROM challenges_challenge WHERE cohort_id = ?", String.class,
				curso.cohorte().id());
	}
}
