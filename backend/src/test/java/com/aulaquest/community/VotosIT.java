package com.aulaquest.community;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.community.Comunidad.Cuenta;
import com.aulaquest.community.Comunidad.Curso;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.community.Comunidad.aceptar;
import static com.aulaquest.community.Comunidad.body;
import static com.aulaquest.community.Comunidad.borrar;
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.hilo;
import static com.aulaquest.community.Comunidad.items;
import static com.aulaquest.community.Comunidad.mapa;
import static com.aulaquest.community.Comunidad.pregunta;
import static com.aulaquest.community.Comunidad.problema;
import static com.aulaquest.community.Comunidad.respuesta;
import static com.aulaquest.community.Comunidad.respuestas;
import static com.aulaquest.community.Comunidad.votarPublicacion;
import static com.aulaquest.community.Comunidad.votarRespuesta;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterios 9 a 11: votar, la carrera de votos a la vez y la respuesta aceptada. */
@IntegrationTest
class VotosIT {

	private final TestOrganizations organizations;
	private final Comunidad comunidad;
	private final JdbcTemplate jdbc;
	private final PublicacionesIT.Oyente oyente;

	@Autowired
	VotosIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			PublicacionesIT.Oyente oyente) {
		this.organizations = organizations;
		this.comunidad = new Comunidad(accounts, http);
		this.jdbc = jdbc;
		this.oyente = oyente;
	}

	// --- Criterio 9 ---

	/** +1 sube el puntaje en 1; +1 otra vez lo retira; -1 lo deja en -1 (y al revés, invierte: 2 de diferencia). */
	@Test
	void votar_una_respuesta_ajena_la_sube_la_retira_y_la_invierte() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(b.client(), post);

		assertThat(body(votarRespuesta(curso.alumno(), answer, 1).expectStatus().isOk())).isEqualTo(mapa("score", 1, "myVote", 1));
		assertThat(votos(answer)).isEqualTo(1);
		assertThat(body(votarRespuesta(curso.alumno(), answer, 1).expectStatus().isOk())).isEqualTo(mapa("score", 0, "myVote", 0));
		assertThat(votos(answer)).isZero();
		assertThat(body(votarRespuesta(curso.alumno(), answer, -1).expectStatus().isOk())).isEqualTo(mapa("score", -1, "myVote", -1));
		assertThat(body(votarRespuesta(curso.alumno(), answer, 1).expectStatus().isOk())).isEqualTo(mapa("score", 1, "myVote", 1));
		assertThat(body(votarRespuesta(curso.alumno(), answer, -1).expectStatus().isOk())).isEqualTo(mapa("score", -1, "myVote", -1));
		assertThat(jdbc.queryForObject("SELECT score FROM community_answer WHERE id = ?", Integer.class, answer)).isEqualTo(-1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id = ?", Integer.class, answer)).isEqualTo(1);
		assertThat(items(respuestas(curso.alumno(), post)).get(0)).containsEntry("score", -1).containsEntry("myVote", -1);
		assertThat(items(respuestas(b.client(), post)).get(0)).containsEntry("score", -1).containsEntry("myVote", 0);
	}

	@Test
	void votar_una_publicacion_ajena_cuenta_igual() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));

		assertThat(body(votarPublicacion(b.client(), post, 1).expectStatus().isOk())).isEqualTo(mapa("score", 1, "myVote", 1));
		assertThat(body(votarPublicacion(curso.docente(), post, -1).expectStatus().isOk())).isEqualTo(mapa("score", 0, "myVote", -1));
		assertThat(body(votarPublicacion(b.client(), post, 1).expectStatus().isOk())).isEqualTo(mapa("score", -1, "myVote", 0));

		assertThat(body(hilo(b.client(), post).expectStatus().isOk())).containsEntry("score", -1).containsEntry("myVote", 0);
		assertThat(body(hilo(curso.docente(), post).expectStatus().isOk())).containsEntry("score", -1).containsEntry("myVote", -1);
		assertThat(jdbc.queryForObject("SELECT score FROM community_post WHERE id = ?", Integer.class, post)).isEqualTo(-1);
	}

	/** Votar lo propio da 409, y no deja ni voto ni puntaje. */
	@Test
	void votar_lo_propio_es_409() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(b.client(), post);

		problema(votarPublicacion(curso.alumno(), post, 1), 409, "conflict");
		problema(votarRespuesta(b.client(), answer, 1), 409, "conflict");
		problema(votarRespuesta(b.client(), answer, -1), 409, "conflict");

		assertThat(jdbc.queryForObject("SELECT score FROM community_post WHERE id = ?", Integer.class, post)).isZero();
		assertThat(jdbc.queryForObject("SELECT score FROM community_answer WHERE id = ?", Integer.class, answer)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id IN (?, ?)", Integer.class, post, answer)).isZero();
	}

	/** El voto es 1 o -1: lo demás es 400, también el decimal y el texto (lo rechaza {@code platform}). */
	@Test
	void el_voto_es_1_o_menos_1() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(b.client(), post);

		for (Object valor : new Object[] {0, 2, -2, 100, "x", 1.5, true, null}) {
			votarRespuesta(curso.alumno(), answer, valor).expectStatus().isBadRequest();
			votarPublicacion(b.client(), post, valor).expectStatus().isBadRequest();
		}
		problema(Comunidad.put(curso.alumno(), Comunidad.BASE + "/answers/{id}/vote", Map.of(), answer), 400, "validation-error");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id IN (?, ?)", Integer.class, post, answer)).isZero();
	}

	@Test
	void no_se_vota_lo_borrado_ni_lo_inexistente() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(b.client(), post);
		borrar(b.client(), Comunidad.BASE + "/answers/{id}", answer).expectStatus().isNoContent();

		problema(votarRespuesta(curso.alumno(), answer, 1), 404, "not-found");
		problema(votarRespuesta(curso.alumno(), UUID.randomUUID(), 1), 404, "not-found");
		problema(votarPublicacion(curso.alumno(), UUID.randomUUID(), 1), 404, "not-found");
	}

	// --- Criterio 10: la carrera ---

	@Test
	void muchos_votos_a_la_vez_sobre_una_respuesta_y_una_publicacion_no_pierden_ninguno() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		List<RestTestClient> votantes = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			votantes.add(comunidad.alumno(curso, "Votante" + i).client());
		}

		List<Integer> sobreRespuesta = simultaneos(votantes, cliente -> votarRespuesta(cliente, answer, 1));
		List<Integer> sobrePost = simultaneos(votantes, cliente -> votarPublicacion(cliente, post, -1));

		assertThat(sobreRespuesta).containsOnly(200);
		assertThat(sobrePost).containsOnly(200);
		assertThat(jdbc.queryForObject("SELECT score FROM community_answer WHERE id = ?", Integer.class, answer)).isEqualTo(8);
		assertThat(jdbc.queryForObject("SELECT score FROM community_post WHERE id = ?", Integer.class, post)).isEqualTo(-8);
		assertThat(votos(answer)).isEqualTo(8);
		assertThat(votos(post)).isEqualTo(-8);
	}

	/** Dos pedidos a la vez de la misma persona: se ordenan (el segundo retira lo del primero) y el puntaje sigue siendo la suma de los votos. */
	@Test
	void el_mismo_voto_pedido_dos_veces_a_la_vez_deja_el_puntaje_igual_a_la_suma_de_los_votos() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		Cuenta b = comunidad.alumno(curso, "Beltran");

		List<Integer> estados = simultaneos(List.of(b.client(), b.client()), cliente -> votarRespuesta(cliente, answer, 1));

		assertThat(estados).containsOnly(200);
		assertThat(jdbc.queryForObject("SELECT score FROM community_answer WHERE id = ?", Integer.class, answer)).isZero();
		assertThat(votos(answer)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id = ?", Integer.class, answer)).isZero();
	}

	// --- Criterio 11: aceptar ---

	@Test
	void quien_pregunto_acepta_una_respuesta_ajena_y_se_publica_el_evento() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(b.client(), post);

		assertThat(body(aceptar(curso.alumno(), answer).expectStatus().isOk())).containsEntry("acceptedAnswerId", answer.toString());

		assertThat(body(hilo(b.client(), post).expectStatus().isOk())).containsEntry("acceptedAnswerId", answer.toString());
		assertThat(items(respuestas(b.client(), post)).get(0)).containsEntry("accepted", true);
		assertThat(oyente.aceptadasDe(post)).singleElement().satisfies(evento -> {
			assertThat(evento.answerId()).isEqualTo(answer);
			assertThat(evento.answerAuthorId()).isEqualTo(b.id());
			assertThat(evento.acceptedBy()).isEqualTo(curso.alumnoId());
			assertThat(evento.postTitle()).startsWith("Duda sobre el práctico");
			assertThat(evento.cohortId()).isEqualTo(curso.cohorte().id());
		});
	}

	@Test
	void aceptar_otra_reemplaza_a_la_anterior_y_aceptar_la_misma_la_quita_sin_avisar() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID primera = respuesta(b.client(), post);
		UUID segunda = respuesta(curso.docente(), post);

		aceptar(curso.alumno(), primera).expectStatus().isOk();
		assertThat(body(aceptar(curso.alumno(), segunda).expectStatus().isOk())).containsEntry("acceptedAnswerId", segunda.toString());

		List<Map<String, Object>> filas = items(respuestas(curso.alumno(), post));
		assertThat(filas.stream().filter(fila -> Boolean.TRUE.equals(fila.get("accepted"))).map(fila -> fila.get("id")))
				.containsExactly(segunda.toString());
		assertThat(oyente.aceptadasDe(post)).hasSize(2);

		Map<String, Object> quitada = body(aceptar(curso.alumno(), segunda).expectStatus().isOk());

		assertThat(quitada).containsEntry("acceptedAnswerId", null);
		assertThat(jdbc.queryForObject("SELECT accepted_answer_id FROM community_post WHERE id = ?", UUID.class, post)).isNull();
		assertThat(oyente.aceptadasDe(post)).as("quitar la aceptación no publica nada").hasSize(2);
		assertThat(items(respuestas(curso.alumno(), post))).allSatisfy(fila -> assertThat(fila).containsEntry("accepted", false));
	}

	@Test
	void aceptar_la_propia_es_409_y_otro_alumno_o_un_docente_reciben_403() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID propia = respuesta(curso.alumno(), post);
		UUID ajena = respuesta(b.client(), post);

		problema(aceptar(curso.alumno(), propia), 409, "conflict");
		problema(aceptar(b.client(), ajena), 403, "forbidden");
		problema(aceptar(b.client(), propia), 403, "forbidden");
		problema(aceptar(curso.docente(), ajena), 403, "forbidden");
		problema(aceptar(curso.alumno(), UUID.randomUUID()), 404, "not-found");

		assertThat(jdbc.queryForObject("SELECT accepted_answer_id FROM community_post WHERE id = ?", UUID.class, post)).isNull();
		assertThat(oyente.aceptadasDe(post)).isEmpty();
	}

	@Test
	void una_publicacion_bloqueada_no_acepta_y_una_cerrada_si() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(b.client(), post);

		jdbc.update("UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?", post);
		problema(aceptar(curso.alumno(), answer), 409, "conflict");
		jdbc.update("UPDATE community_post SET status = 'CLOSED', status_before_lock = NULL WHERE id = ?", post);

		aceptar(curso.alumno(), answer).expectStatus().isOk();
	}

	/** Una respuesta oculta no se acepta (ni la ve quien preguntó); una borrada, tampoco; borrar la aceptada la deja sin aceptada. */
	@Test
	void una_respuesta_oculta_o_borrada_no_se_acepta() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID oculta = respuesta(b.client(), post);
		UUID borrada = respuesta(b.client(), post);
		jdbc.update("UPDATE community_answer SET hidden = true WHERE id = ?", oculta);
		borrar(b.client(), Comunidad.BASE + "/answers/{id}", borrada).expectStatus().isNoContent();

		problema(aceptar(curso.alumno(), oculta), 404, "not-found");
		problema(aceptar(curso.alumno(), borrada), 404, "not-found");
	}

	/** Dos aceptaciones a la vez de quien preguntó: queda una sola aceptada, la que se ordenó última. */
	@Test
	void dos_aceptaciones_a_la_vez_dejan_una_sola_aceptada() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID primera = respuesta(b.client(), post);
		UUID segunda = respuesta(curso.docente(), post);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			CountDownLatch salida = new CountDownLatch(1);
			List<Future<Integer>> pedidos = new ArrayList<>();
			for (UUID cual : List.of(primera, segunda)) {
				pedidos.add(pool.submit(() -> {
					salida.await();
					return aceptar(curso.alumno(), cual).returnResult(String.class).getStatus().value();
				}));
			}
			salida.countDown();
			for (Future<Integer> pedido : pedidos) {
				assertThat(pedido.get(30, TimeUnit.SECONDS)).isEqualTo(200);
			}
		} finally {
			pool.shutdownNow();
		}

		UUID aceptada = jdbc.queryForObject("SELECT accepted_answer_id FROM community_post WHERE id = ?", UUID.class, post);
		assertThat(aceptada).isIn(primera, segunda);
		assertThat(items(respuestas(curso.alumno(), post)).stream().filter(fila -> Boolean.TRUE.equals(fila.get("accepted"))))
				.hasSize(1);
		assertThat(oyente.aceptadasDe(post)).hasSize(2);
	}

	// --- Ayudas ---

	/** Lo que suman los votos de esa cosa, leído de la tabla de votos. */
	private int votos(UUID target) {
		return jdbc.queryForObject("SELECT COALESCE(SUM(value), 0) FROM community_vote WHERE target_id = ?", Integer.class, target);
	}

	/** El mismo pedido de cada cliente, todos a la vez; devuelve los estados. */
	private List<Integer> simultaneos(List<RestTestClient> clientes, java.util.function.Function<RestTestClient, RestTestClient.ResponseSpec> pedido)
			throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(clientes.size());
		try {
			CountDownLatch salida = new CountDownLatch(1);
			List<Future<Integer>> futuros = new ArrayList<>();
			for (RestTestClient cliente : clientes) {
				futuros.add(pool.submit(() -> {
					salida.await();
					return pedido.apply(cliente).returnResult(String.class).getStatus().value();
				}));
			}
			salida.countDown();
			List<Integer> estados = new ArrayList<>();
			for (Future<Integer> futuro : futuros) {
				estados.add(futuro.get(60, TimeUnit.SECONDS));
			}
			return estados;
		} finally {
			pool.shutdownNow();
		}
	}
}
