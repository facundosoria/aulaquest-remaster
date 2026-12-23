package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.cargarPedido;
import static com.aulaquest.theoretical.Teorico.componer;
import static com.aulaquest.theoretical.Teorico.componerCon;
import static com.aulaquest.theoretical.Teorico.composicion;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.pregunta;
import static com.aulaquest.theoretical.Teorico.responder;
import static com.aulaquest.theoretical.Teorico.revision;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La pregunta abierta en el banco ({@code docs/specs/theoretical-correccion}, criterios 1 y 2). Todavía no se puede
 * publicar un desafío que la use; para ver lo que recibe el alumno, el test publica con otra pregunta y la cambia en
 * la base.
 */
@IntegrationTest
class AbiertasIT {

	private static final String RUBRICA = "rubrica-que-el-alumno-no-ve";

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	AbiertasIT(TestOrganizations organizations, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void el_docente_carga_una_abierta_con_y_sin_consigna_y_rubrica() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		cargar(curso.docente(), cohorte, abierta("Sin nada", Map.of(), Map.of()));
		cargar(curso.docente(), cohorte, abierta("En el borde", Map.of("instructions", "한".repeat(5_000)),
				Map.of("rubric", "한".repeat(5_000))));

		problema(cargarPedido(curso.docente(), cohorte,
				abierta("Larga", Map.of(), Map.of("rubric", "a".repeat(5_001)))), 400, "validation-error");
		problema(cargarPedido(curso.docente(), cohorte,
				abierta("Con otro campo", Map.of("hint", "x"), Map.of())), 400, "validation-error");
	}

	@Test
	void no_se_publica_un_desafio_con_una_abierta_tampoco_dentro_de_un_grupo() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID automatica = cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0));
		UUID otra = cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF2", true, 0));
		UUID abierta = cargar(curso.docente(), cohorte, abierta("Abierta", Map.of(), Map.of()));
		UUID fija = Desafios.crear(curso.docente(), cohorte, Map.of());
		componerCon(curso.docente(), fija, entrada(automatica, 50), entrada(abierta, 50)).expectStatus().isOk();
		UUID sorteada = Desafios.crear(curso.docente(), cohorte, Map.of());
		componer(curso.docente(), sorteada, composicion(List.of(entrada(automatica, 50), entrada(otra, 50, "g"),
				entrada(abierta, 50, "g")), List.of(Map.of("key", "g", "drawCount", 1)))).expectStatus().isOk();

		for (UUID desafio : List.of(fija, sorteada)) {
			noDisponible(Desafios.publicar(curso.docente(), desafio));
			assertThat(jdbc.queryForObject("SELECT status FROM challenges_challenge WHERE id = ?", String.class, desafio))
					.isEqualTo("DRAFT");
		}
	}

	/** Un {@code compose} sin confirmar mete la abierta mientras publicar espera: publicar la ve y no sale. */
	@Test
	void una_abierta_que_entra_mientras_se_publica_tambien_frena_la_publicacion() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Desafios.crear(curso.docente(), cohorte, Map.of());
		componerCon(curso.docente(), desafio,
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0)), 100)).expectStatus().isOk();
		UUID abierta = cargar(curso.docente(), cohorte, abierta("Abierta", Map.of(), Map.of()));

		CountDownLatch cambiada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> componiendo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM theoretical_composition WHERE challenge_id = ? FOR UPDATE", desafio);
				cambiarEnLaBase(desafio, 1, abierta);
				cambiada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(cambiada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<?> publicando = hilos.submit(() -> noDisponible(Desafios.publicar(curso.docente(), desafio)));
			for (int i = 0; i < 200 && esperando() < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando()).as("publicar espera la composición").isEqualTo(1);
			soltar.countDown();
			componiendo.get(10, TimeUnit.SECONDS);
			publicando.get(20, TimeUnit.SECONDS);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	@Test
	void el_alumno_ve_la_consigna_guarda_hasta_5000_y_nunca_recibe_la_rubrica() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID abierta = cargar(curso.docente(), cohorte,
				abierta("Abierta", Map.of("instructions", "Con tus palabras"), Map.of("rubric", RUBRICA)));
		UUID desafio = Teorico.publicado(curso, Map.of("approvalThreshold", 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0)), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("A cambiar", true, 0)), 50));
		cambiarEnLaBase(desafio, 2, abierta);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		String crudo = Teorico.crudo(Teorico.preguntas(curso.alumno(), intento).expectStatus().isOk());
		assertThat(crudo).contains("Con tus palabras").doesNotContain(RUBRICA).doesNotContain("answerKey");
		assertThat(list(Teorico.preguntas(curso.alumno(), intento))).element(1)
				.satisfies(p -> assertThat(p.get("payload")).isEqualTo(Map.of("instructions", "Con tus palabras")));
		responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("text", "\n\"".repeat(2_500))).expectStatus().isOk();
		problema(responder(curso.alumno(), intento, 2, Map.of("text", "a".repeat(5_001))), 400, "validation-error");
		// Se entrega en blanco, que es como sin responder: el intento se cierra en el momento (criterio 4 de la spec).
		responder(curso.alumno(), intento, 2, Map.of("text", "")).expectStatus().isOk();
		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("score", 50.0);

		String revisada = Teorico.crudo(revision(curso.alumno(), intento).expectStatus().isOk());
		// La corrección es visible (la automática trae su clave) y aun así la rúbrica no sale.
		assertThat(revisada).contains("\"correctionVisible\":true").contains("answerKey").doesNotContain(RUBRICA);
		// Lo obtenido sigue la regla de las demás preguntas: de la abierta se ve (0 hasta que se corrija), sin clave.
		assertThat((List<?>) body(revision(curso.alumno(), intento)).get("questions")).element(1)
				.asInstanceOf(InstanceOfAssertFactories.MAP).containsEntry("earned", 0.0).doesNotContainKey("answerKey");
		assertThat(Teorico.crudo(revision(curso.docente(), intento).expectStatus().isOk())).contains(RUBRICA);
	}

	private static Map<String, Object> abierta(String enunciado, Object payload, Object clave) {
		return pregunta("OPEN_ANSWER", enunciado, payload, clave);
	}

	private static Void noDisponible(org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec respuesta) {
		respuesta.expectStatus().isEqualTo(409).expectBody().jsonPath("$.reason").isEqualTo("OPEN_ANSWER_NOT_AVAILABLE");
		return null;
	}

	private void cambiarEnLaBase(UUID desafio, int posicion, UUID pregunta) {
		assertThat(jdbc.update("UPDATE theoretical_composition_entry SET question_version_id ="
				+ " (SELECT id FROM theoretical_question_version WHERE question_id = ?) WHERE position = ? AND composition_id ="
				+ " (SELECT id FROM theoretical_composition WHERE challenge_id = ?)", pregunta, posicion, desafio)).isEqualTo(1);
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%theoretical_composition%");
	}
}
