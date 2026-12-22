package com.aulaquest.community;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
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
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.community.Comunidad.BASE;
import static com.aulaquest.community.Comunidad.PROBLEM;
import static com.aulaquest.community.Comunidad.aceptar;
import static com.aulaquest.community.Comunidad.comentarPublicacion;
import static com.aulaquest.community.Comunidad.editar;
import static com.aulaquest.community.Comunidad.moderar;
import static com.aulaquest.community.Comunidad.reportar;
import static com.aulaquest.community.Comunidad.reporte;
import static com.aulaquest.community.Comunidad.resolver;
import static com.aulaquest.community.Comunidad.validar;
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.pregunta;
import static com.aulaquest.community.Comunidad.publicar;
import static com.aulaquest.community.Comunidad.responder;
import static com.aulaquest.community.Comunidad.respuesta;
import static com.aulaquest.community.Comunidad.votarPublicacion;
import static com.aulaquest.community.Comunidad.votarRespuesta;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La hora y los valores compartidos se toman después del bloqueo ({@code AGENTS.md}, "Cómo se trabaja" n.º 10,
 * {@code carrera-sin-bloqueo}), como en {@code market.HoraDespuesDelBloqueoIT}: el test toma una fila en su propia
 * transacción, espera a que el pedido quede trabado en ella, cambia lo que haga falta, deja pasar el tiempo y
 * recién ahí la suelta. Lo que el pedido decide con el estado, el contador, el puntaje o la hora tiene que verse con
 * lo de después de esperar. Cada operación de {@code community} que decide con algo compartido tiene su caso.
 */
@IntegrationTest
class HoraDespuesDelBloqueoComunidadIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };
	private static final String BLOQUEAR_PUBLICACION = "SELECT id FROM community_post WHERE id = ? FOR UPDATE";
	private static final String BLOQUEAR_RESPUESTA = "SELECT id FROM community_answer WHERE id = ? FOR UPDATE";
	private static final String BLOQUEAR_FORO = "SELECT id FROM community_forum WHERE id = ? FOR UPDATE";
	private static final String BLOQUEAR_COHORTE = "SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE";
	private static final String BLOQUEAR_REPORTE = "SELECT id FROM community_report WHERE id = ? FOR UPDATE";
	/**
	 * Cuánto más se retiene la fila en los casos de la hora. Alcanza con poco: el pedido ya estaba esperando antes de
	 * {@code trabadoA}, así que una hora tomada antes del bloqueo queda antes de {@code soltado} por lo menos lo que
	 * tardan la consulta a {@code pg_stat_activity} y este margen. Antes eran 2 s por caso (10 s entre los cinco).
	 */
	private static final Duration MARGEN = Duration.ofMillis(50);

	private final TestOrganizations organizations;
	private final Comunidad comunidad;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final PublicacionesIT.Oyente oyente;

	@Autowired
	HoraDespuesDelBloqueoComunidadIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			JdbcTemplate jdbc, PlatformTransactionManager transactions, PublicacionesIT.Oyente oyente) {
		this.oyente = oyente;
		this.organizations = organizations;
		this.comunidad = new Comunidad(accounts, http);
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	// --- Responder ---

	/**
	 * El estado de la publicación se lee después del bloqueo: la respuesta espera la publicación mientras alguien la
	 * bloquea, y es 409 {@code post-not-open} aunque al llegar estuviera abierta. Sin releer la fila, la
	 * instancia que ya estaba cargada diría "abierta" y la respuesta se crearía.
	 */
	@Test
	void una_respuesta_que_espera_la_publicacion_mientras_se_bloquea_no_se_crea() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?",
				() -> responder(b.client(), post, "llego antes del bloqueo").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "post-not-open")
				.containsEntry("status", "LOCKED");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_answer WHERE post_id = ?", Integer.class, post)).isZero();
		assertThat(jdbc.queryForObject("SELECT answers_count FROM community_post WHERE id = ?", Integer.class, post)).isZero();
	}

	/**
	 * La hora de la respuesta y la de la última actividad de la publicación son de después de esperar: no pueden ser
	 * anteriores al momento en que se soltó el bloqueo.
	 */
	@Test
	void la_hora_de_una_respuesta_es_de_despues_de_esperar_la_publicacion() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now().plus(MARGEN), null,
				() -> responder(b.client(), post, "espera la publicación").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(201);
		Instant creada = instante("SELECT created_at FROM community_answer WHERE post_id = ?", post);
		Instant actividad = instante("SELECT last_activity_at FROM community_post WHERE id = ?", post);
		assertThat(trabado.trabadoA()).isBefore(trabado.soltado());
		assertThat(creada).as("la respuesta se creó después de esperar").isAfterOrEqualTo(trabado.soltado());
		assertThat(actividad).isAfterOrEqualTo(trabado.soltado());
	}

	/**
	 * Lo mismo esperando la cohorte ({@code confirmStudying} la toma para compartir después de la publicación): la
	 * hora se vuelve a tomar después de ese segundo bloqueo.
	 */
	@Test
	void la_hora_de_una_respuesta_es_de_despues_de_esperar_la_cohorte() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_COHORTE, curso.cohorte().id(),
				"courses_cohort", Instant.now().plus(MARGEN), null,
				() -> responder(b.client(), post, "espera la cohorte").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(201);
		assertThat(instante("SELECT created_at FROM community_answer WHERE post_id = ?", post)).isAfterOrEqualTo(trabado.soltado());
		assertThat(instante("SELECT last_activity_at FROM community_post WHERE id = ?", post)).isAfterOrEqualTo(trabado.soltado());
	}

	/**
	 * La cohorte se archiva mientras la respuesta espera su fila: el estado se lee después del bloqueo y es 409
	 * {@code community-read-only}, aunque al llegar estuviera activa y el aviso del archivo no llegue nunca.
	 */
	@Test
	void una_respuesta_que_espera_la_cohorte_mientras_se_archiva_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_COHORTE, curso.cohorte().id(),
				"courses_cohort", Instant.now(), "UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?",
				() -> responder(b.client(), post, "espera la cohorte").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "community-read-only");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_answer WHERE post_id = ?", Integer.class, post)).isZero();
	}

	// --- Comentar ---

	/** El tope de comentarios se cuenta después del bloqueo: si mientras se espera llega al tope, el comentario es 409. */
	@Test
	void un_comentario_que_espera_la_publicacion_mientras_llega_al_tope_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET comments_count = 100 WHERE id = ?",
				() -> comentarPublicacion(b.client(), post, "el que sobra").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "community-limit")
				.containsEntry("limit", 100);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_comment WHERE post_id = ?", Integer.class, post)).isZero();
		assertThat(jdbc.queryForObject("SELECT comments_count FROM community_post WHERE id = ?", Integer.class, post)).isEqualTo(100);
	}

	@Test
	void un_comentario_a_una_respuesta_que_espera_mientras_se_bloquea_la_publicacion_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?",
				() -> Comunidad.comentarRespuesta(b.client(), answer, "llego antes").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "post-not-open");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_comment WHERE post_id = ?", Integer.class, post)).isZero();
	}

	// --- Votar ---

	/**
	 * El puntaje se suma sobre el de después de esperar: mientras el voto espera la respuesta, otro la deja en 5, y
	 * el voto la lleva a 6. Con la instancia que ya estaba cargada (puntaje 0) el voto la dejaría en 1 y pisaría el 5.
	 */
	@Test
	void un_voto_que_espera_la_respuesta_se_suma_al_puntaje_de_despues_de_esperar() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_RESPUESTA, answer, "community_answer",
				Instant.now(), "UPDATE community_answer SET score = 5 WHERE id = ?",
				() -> votarRespuesta(curso.alumno(), answer, 1).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(200);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("score", 6).containsEntry("myVote", 1);
		assertThat(jdbc.queryForObject("SELECT score FROM community_answer WHERE id = ?", Integer.class, answer)).isEqualTo(6);
	}

	@Test
	void un_voto_que_espera_la_publicacion_se_suma_al_puntaje_de_despues_de_esperar() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET score = 5 WHERE id = ?",
				() -> votarPublicacion(b.client(), post, -1).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getResponseBody()).containsEntry("score", 4).containsEntry("myVote", -1);
		assertThat(jdbc.queryForObject("SELECT score FROM community_post WHERE id = ?", Integer.class, post)).isEqualTo(4);
	}

	/**
	 * Votar una respuesta lee el estado de la publicación y escribe en la respuesta: espera la publicación (compartida)
	 * y, si mientras tanto se bloquea, es 409 y no se vota.
	 */
	@Test
	void un_voto_a_una_respuesta_que_espera_mientras_se_bloquea_la_publicacion_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?",
				() -> votarRespuesta(curso.alumno(), answer, 1).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "post-not-open");
		assertThat(jdbc.queryForObject("SELECT score FROM community_answer WHERE id = ?", Integer.class, answer)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id = ?", Integer.class, answer)).isZero();
	}

	/** El voto que ya había se lee después del bloqueo: si mientras se espera el votante retira el suyo, el pedido lo toma como nuevo. */
	@Test
	void un_voto_que_espera_la_respuesta_lee_el_voto_de_despues_de_esperar() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		votarRespuesta(curso.alumno(), answer, 1).expectStatus().isOk();

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_RESPUESTA, answer, "community_answer",
				Instant.now(), "UPDATE community_answer SET score = 0 WHERE id = ?",
				() -> votarRespuesta(curso.alumno(), answer, 1).expectBody(MAPA).returnResult());

		// El voto de antes existe (+1): repetirlo lo retira, y el puntaje parte del 0 que dejó el otro.
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("score", -1).containsEntry("myVote", 0);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id = ?", Integer.class, answer)).isZero();
	}

	// --- Aceptar, editar, publicar ---

	@Test
	void una_aceptacion_que_espera_la_publicacion_mientras_se_bloquea_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?",
				() -> aceptar(curso.alumno(), answer).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(jdbc.queryForObject("SELECT accepted_answer_id FROM community_post WHERE id = ?", UUID.class, post)).isNull();
	}

	/** Aceptar espera la publicación mientras otra respuesta se acepta: la que llega después reemplaza, no se pisa por una lectura vieja. */
	@Test
	void una_aceptacion_que_espera_la_publicacion_reemplaza_a_la_que_se_acepto_mientras_tanto() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		respuesta(curso.docente(), post);
		UUID segunda = respuesta(curso.docente(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET accepted_answer_id = '" + segunda + "' WHERE id = ?",
				() -> aceptar(curso.alumno(), segunda).expectBody(MAPA).returnResult());

		// Con la aceptada de después de esperar (la misma segunda), aceptarla otra vez la quita.
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(200);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("acceptedAnswerId", null);
		assertThat(jdbc.queryForObject("SELECT accepted_answer_id FROM community_post WHERE id = ?", UUID.class, post)).isNull();
	}

	@Test
	void una_edicion_del_autor_que_espera_la_publicacion_mientras_se_bloquea_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?",
				() -> editar(curso.alumno(), BASE + "/posts/{id}", Map.of("body", "cambio tarde"), post).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(jdbc.queryForObject("SELECT body FROM community_post WHERE id = ?", String.class, post)).isEqualTo(Comunidad.CUERPO);
	}

	/** Un foro que se archiva mientras alguien publica en él: la publicación espera el foro y no se crea. */
	@Test
	void una_publicacion_que_espera_el_foro_mientras_se_archiva_no_se_crea() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_FORO, foro, "community_forum",
				Instant.now(), "UPDATE community_forum SET archived = true WHERE id = ?",
				() -> publicar(curso.alumno(), foro, "Una pregunta que llega tarde", Comunidad.CUERPO, java.util.List.of())
						.expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "conflict");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_post WHERE forum_id = ?", Integer.class, foro)).isZero();
	}

	/** Y la otra mitad: archivar un foro espera a quien está escribiendo en él (lo tiene para compartir) y recién después lo archiva. */
	@Test
	void archivar_un_foro_espera_a_quien_esta_escribiendo_en_el() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		CountDownLatch dentro = new CountDownLatch(1);
		CountDownLatch seguir = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			// Quien escribe tiene el foro para compartir hasta el final de su transacción.
			Future<?> escritor = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM community_forum WHERE id = ? FOR SHARE", foro);
				dentro.countDown();
				try {
					seguir.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(dentro.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> archivo = hilos.submit(() -> Comunidad.archivarForo(curso.docente(), foro)
					.returnResult(String.class).getStatus().value());
			for (int i = 0; i < 200 && esperando("community_forum") < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando("community_forum")).as("archivar espera a quien escribe en el foro").isPositive();
			assertThat(archivo.isDone()).isFalse();
			seguir.countDown();
			escritor.get(10, TimeUnit.SECONDS);
			assertThat(archivo.get(20, TimeUnit.SECONDS)).isEqualTo(200);
		} finally {
			seguir.countDown();
			hilos.shutdownNow();
		}
		assertThat(jdbc.queryForObject("SELECT archived FROM community_forum WHERE id = ?", Boolean.class, foro)).isTrue();
	}

	/**
	 * Editar un foro a la vez que se archiva (hallazgo A1 de la revisión): los dos esperan a quien escribe en el foro.
	 * Cada uno relee la fila con el bloqueo puesto, así que ninguno pisa lo del otro: el foro queda archivado y con el
	 * título nuevo, la hora de los dos es de después de esperar, y en él ya no se publica. Sin el bloqueo, la edición
	 * guardaba la fila que leyó antes ({@code archived = false}) y el foro quedaba abierto.
	 */
	@Test
	void editar_un_foro_a_la_vez_que_se_archiva_no_lo_desarchiva() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);

		Instant soltado = archivarALaVezQue(curso, foro, () -> Comunidad.editarForo(curso.docente(), foro,
				Map.of("title", "Otro título a la vez")).returnResult(String.class).getStatus().value());

		assertThat(jdbc.queryForObject("SELECT title FROM community_forum WHERE id = ?", String.class, foro))
				.isEqualTo("Otro título a la vez");
		assertThat(instante("SELECT updated_at FROM community_forum WHERE id = ?", foro)).isAfterOrEqualTo(soltado);
	}

	/** Lo mismo con reordenar los foros de la cohorte: el orden nuevo queda y el foro sigue archivado. */
	@Test
	void reordenar_los_foros_a_la_vez_que_se_archiva_uno_no_lo_desarchiva() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		UUID otro = foro(curso);

		Instant soltado = archivarALaVezQue(curso, foro, () -> Comunidad.ordenarForos(curso.docente(),
				curso.cohorte().id(), java.util.List.of(otro, foro)).returnResult(String.class).getStatus().value());

		assertThat(jdbc.queryForObject("SELECT display_order FROM community_forum WHERE id = ?", Integer.class, foro))
				.isEqualTo(1);
		assertThat(instante("SELECT updated_at FROM community_forum WHERE id = ?", foro)).isAfterOrEqualTo(soltado);
	}

	/**
	 * Una escritura del personal espera la cohorte como la de un alumno (hallazgo A2 de la revisión): si la cohorte se
	 * archiva mientras tanto, es 409 {@code community-read-only} y el voto no queda. Sin tomar la cohorte para
	 * compartir, el voto del docente se confirmaba después del archivo.
	 */
	@Test
	void un_voto_del_personal_que_espera_la_cohorte_mientras_se_archiva_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_COHORTE, curso.cohorte().id(),
				"courses_cohort", Instant.now(), "UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?",
				() -> votarPublicacion(curso.docente(), post, 1).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "community-read-only");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id = ?", Integer.class, post)).isZero();
	}

	/** Lo mismo al crear un foro, que no toma ninguna fila de {@code community} antes de la cohorte. */
	@Test
	void un_foro_que_espera_la_cohorte_mientras_se_archiva_no_se_crea() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_COHORTE, curso.cohorte().id(),
				"courses_cohort", Instant.now(), "UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?",
				() -> Comunidad.crearForo(curso.docente(), curso.cohorte().id(), "Llega tarde").expectBody(MAPA)
						.returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "community-read-only");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_forum WHERE cohort_id = ?", Integer.class,
				curso.cohorte().id())).isZero();
	}

	/**
	 * Quien escribe en el foro lo tiene para compartir; el docente lo archiva y, ya trabado el archivo, llega
	 * {@code segundo}. Se suelta: los dos responden 200, el foro queda archivado, la hora del archivo es de después de
	 * soltar y publicar en él es 409. Devuelve el momento en que se soltó.
	 */
	private Instant archivarALaVezQue(Curso curso, UUID foro, Callable<Integer> segundo) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		Instant soltado;
		EntityExchangeResult<Map<String, Object>> archivado;
		try {
			Future<?> escritor = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM community_forum WHERE id = ? FOR SHARE", foro);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<EntityExchangeResult<Map<String, Object>>> archivo = hilos.submit(
					() -> Comunidad.archivarForo(curso.docente(), foro).expectBody(MAPA).returnResult());
			esperarQueEsperen("community_forum", 1);
			Future<Integer> otro = hilos.submit(segundo);
			esperarQueEsperen("community_forum", 2);
			Thread.sleep(20);
			soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			escritor.get(10, TimeUnit.SECONDS);
			archivado = archivo.get(20, TimeUnit.SECONDS);
			assertThat(otro.get(20, TimeUnit.SECONDS)).isEqualTo(200);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
		assertThat(archivado.getStatus().value()).isEqualTo(200);
		assertThat(jdbc.queryForObject("SELECT archived FROM community_forum WHERE id = ?", Boolean.class, foro))
				.as("el segundo pedido no pisa el archivo").isTrue();
		assertThat(Instant.parse((String) archivado.getResponseBody().get("updatedAt"))).isAfterOrEqualTo(soltado);
		assertThat(publicar(curso.alumno(), foro, "Una pregunta en el foro archivado", Comunidad.CUERPO,
				java.util.List.of()).returnResult(String.class).getStatus().value()).isEqualTo(409);
		return soltado;
	}

	private void esperarQueEsperen(String tabla, int cuantos) throws InterruptedException {
		for (int i = 0; i < 200 && esperando(tabla) < cuantos; i++) {
			Thread.sleep(25);
		}
		assertThat(esperando(tabla)).as("pedidos que esperan la fila de " + tabla).isGreaterThanOrEqualTo(cuantos);
	}

	// --- Moderar y validar ---

	/**
	 * Ocultar decide con el estado de la publicación que se lee después del bloqueo: mientras espera, otro la oculta, y
	 * el pedido es 409 sin otra línea en el registro. Con la instancia que ya estaba cargada diría "visible" y la
	 * ocultaría dos veces.
	 */
	@Test
	void una_moderacion_que_espera_la_publicacion_mientras_se_oculta_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET hidden = true WHERE id = ?",
				() -> moderar(curso.docente(), "posts", post, "HIDE", "llego segundo").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "conflict");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE post_id = ?", Integer.class,
				post)).isZero();
		assertThat(oyente.ocultadasDe(post)).isEmpty();
	}

	/** Cerrar decide con el estado de después de esperar: si mientras tanto se bloqueó, es 409 y sigue bloqueada. */
	@Test
	void cerrar_que_espera_la_publicacion_mientras_se_bloquea_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_PUBLICACION, post, "community_post",
				Instant.now(), "UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?",
				() -> moderar(curso.docente(), "posts", post, "CLOSE", "llego segundo").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(jdbc.queryForObject("SELECT status FROM community_post WHERE id = ?", String.class, post)).isEqualTo("LOCKED");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE post_id = ?", Integer.class,
				post)).isZero();
	}

	/** La hora de la acción y de la respuesta moderada son de después de esperar la respuesta. */
	@Test
	void la_hora_de_una_moderacion_es_de_despues_de_esperar() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.alumno(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_RESPUESTA, answer, "community_answer",
				Instant.now().plus(MARGEN), null,
				() -> moderar(curso.docente(), "answers", answer, "HIDE", "espera").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(200);
		assertThat(instante("SELECT created_at FROM community_moderation_action WHERE target_id = ?", answer))
				.isAfterOrEqualTo(trabado.soltado());
		assertThat(instante("SELECT updated_at FROM community_answer WHERE id = ?", answer)).isAfterOrEqualTo(trabado.soltado());
	}

	/** Lo que se borra mientras se espera ya no se modera: 404 y nada en el registro. */
	@Test
	void una_moderacion_que_espera_mientras_se_borra_lo_moderado_es_404() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.alumno(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_RESPUESTA, answer, "community_answer",
				Instant.now(), "UPDATE community_answer SET deleted = true WHERE id = ?",
				() -> moderar(curso.docente(), "answers", answer, "HIDE", "espera").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(404);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE target_id = ?", Integer.class,
				answer)).isZero();
	}

	/** Dar el sello decide con el de después de esperar: si otro ya lo dio, es 200 sin otra línea ni otro evento. */
	@Test
	void un_sello_que_espera_la_respuesta_mientras_otro_la_valida_no_deja_otra_linea() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.alumno(), post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_RESPUESTA, answer, "community_answer",
				Instant.now(), "UPDATE community_answer SET validated = true WHERE id = ?",
				() -> validar(curso.docente(), "answers", answer).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(200);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("validated", true);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE target_id = ?", Integer.class,
				answer)).isZero();
		assertThat(oyente.validadasDe(post)).isEmpty();
	}

	// --- Reportar y resolver ---

	/** Reportar espera la cohorte (la toma para compartir): si se archiva mientras tanto, es 409 y no queda el reporte. */
	@Test
	void un_reporte_que_espera_la_cohorte_mientras_se_archiva_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(comunidad.alumno(curso, "Beltran").client(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_COHORTE, curso.cohorte().id(),
				"courses_cohort", Instant.now(), "UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?",
				() -> reportar(curso.alumno(), "posts", post, "SPAM", null).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "community-read-only");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_report WHERE target_id = ?", Integer.class, post)).isZero();
		assertThat(oyente.reportesDe(post)).isEmpty();
	}

	/** La hora del reporte es de después de esperar la cohorte. */
	@Test
	void la_hora_de_un_reporte_es_de_despues_de_esperar_la_cohorte() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(comunidad.alumno(curso, "Beltran").client(), foro(curso));

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_COHORTE, curso.cohorte().id(),
				"courses_cohort", Instant.now().plus(MARGEN), null,
				() -> reportar(curso.alumno(), "posts", post, "SPAM", null).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(201);
		assertThat(instante("SELECT created_at FROM community_report WHERE target_id = ?", post))
				.isAfterOrEqualTo(trabado.soltado());
	}

	/**
	 * Resolver decide con el estado del reporte de después de esperar: mientras espera, otro moderador lo resuelve, y
	 * el pedido es 409 sin pisar las notas del otro ni publicar otro evento. Con la instancia que ya estaba cargada
	 * diría "pendiente" y lo resolvería otra vez.
	 */
	@Test
	void una_resolucion_que_espera_el_reporte_mientras_lo_resuelve_otro_es_409() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(comunidad.alumno(curso, "Beltran").client(), foro(curso));
		UUID reporte = reporte(curso.alumno(), "posts", post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_REPORTE, reporte, "community_report",
				Instant.now(), "UPDATE community_report SET status = 'RESOLVED', resolution_notes = 'otro', "
						+ "resolved_by = reporter_id, resolved_at = now() WHERE id = ?",
				() -> resolver(curso.docente(), reporte, "DISMISSED", "llego segundo").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(jdbc.queryForObject("SELECT resolution_notes FROM community_report WHERE id = ?", String.class, reporte))
				.isEqualTo("otro");
		assertThat(jdbc.queryForObject("SELECT status FROM community_report WHERE id = ?", String.class, reporte))
				.isEqualTo("RESOLVED");
		assertThat(oyente.resueltosDe(post)).isEmpty();
	}

	/** La hora de la resolución es de después de esperar el reporte. */
	@Test
	void la_hora_de_una_resolucion_es_de_despues_de_esperar_el_reporte() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(comunidad.alumno(curso, "Beltran").client(), foro(curso));
		UUID reporte = reporte(curso.alumno(), "posts", post);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(BLOQUEAR_REPORTE, reporte, "community_report",
				Instant.now().plus(MARGEN), null,
				() -> resolver(curso.docente(), reporte, "RESOLVED", "espera").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(200);
		assertThat(instante("SELECT resolved_at FROM community_report WHERE id = ?", reporte))
				.isAfterOrEqualTo(trabado.soltado());
		assertThat(oyente.resueltosDe(post)).singleElement().satisfies(evento -> assertThat(evento.occurredAt())
				.isAfterOrEqualTo(trabado.soltado()));
	}

	// --- Cómo se traba ---

	/**
	 * Toma la fila ({@code tomar}) en una transacción del test, larga el pedido, espera a que esté trabado en
	 * {@code tabla}, corre {@code cambio} (si hay) en la misma transacción, deja pasar el tiempo hasta
	 * {@code soltarDespuesDe} y suelta.
	 */
	private <T> Trabado<T> trabar(String tomar, UUID fila, String tabla, Instant soltarDespuesDe, String cambio,
			Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch trabadoYa = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomar, fila);
				tomada.countDown();
				try {
					trabadoYa.await(20, TimeUnit.SECONDS);
					if (cambio != null) {
						jdbc.update(cambio, fila);
					}
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			for (int i = 0; i < 200 && esperando(tabla) < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando(tabla)).as("el pedido espera la fila de " + tabla).isPositive();
			Instant trabadoA = Instant.now();
			trabadoYa.countDown();
			Duration falta = Duration.between(Instant.now(), soltarDespuesDe);
			if (!falta.isNegative()) {
				Thread.sleep(falta.toMillis() + 20);
			}
			// Si el margen ya pasó, el reloj puede no haber avanzado un microsegundo: se espera a que avance.
			while (!Instant.now().truncatedTo(ChronoUnit.MICROS).isAfter(trabadoA)) {
				Thread.onSpinWait();
			}
			Instant soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return new Trabado<>(respuesta.get(20, TimeUnit.SECONDS), trabadoA, soltado);
		} finally {
			trabadoYa.countDown();
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	record Trabado<T>(T respuesta, Instant trabadoA, Instant soltado) {
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%" + tabla + "%");
	}

	private Instant instante(String sql, UUID id) {
		Timestamp hora = jdbc.queryForObject(sql, Timestamp.class, id);
		return hora.toInstant();
	}
}
