package com.aulaquest.community;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.community.Comunidad.Cuenta;
import com.aulaquest.community.Comunidad.Curso;
import com.aulaquest.community.spi.event.AnswerAccepted;
import com.aulaquest.community.spi.event.AnswerPosted;
import com.aulaquest.community.spi.event.CommentPosted;
import com.aulaquest.community.spi.event.ContentHidden;
import com.aulaquest.community.spi.event.ContentType;
import com.aulaquest.community.spi.event.ContentValidated;
import com.aulaquest.community.spi.event.ReportCreated;
import com.aulaquest.community.spi.event.ReportResolved;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import static com.aulaquest.community.Comunidad.BASE;
import static com.aulaquest.community.Comunidad.CUERPO;
import static com.aulaquest.community.Comunidad.aceptar;
import static com.aulaquest.community.Comunidad.archivarForo;
import static com.aulaquest.community.Comunidad.body;
import static com.aulaquest.community.Comunidad.borrar;
import static com.aulaquest.community.Comunidad.comentarPublicacion;
import static com.aulaquest.community.Comunidad.comentarRespuesta;
import static com.aulaquest.community.Comunidad.editar;
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.hilo;
import static com.aulaquest.community.Comunidad.id;
import static com.aulaquest.community.Comunidad.ids;
import static com.aulaquest.community.Comunidad.items;
import static com.aulaquest.community.Comunidad.listado;
import static com.aulaquest.community.Comunidad.mapa;
import static com.aulaquest.community.Comunidad.pregunta;
import static com.aulaquest.community.Comunidad.problema;
import static com.aulaquest.community.Comunidad.publicar;
import static com.aulaquest.community.Comunidad.responder;
import static com.aulaquest.community.Comunidad.respuesta;
import static com.aulaquest.community.Comunidad.respuestas;
import static com.aulaquest.community.Comunidad.votarPublicacion;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 4 a 8 (y la lectura de lo oculto del 15): publicar, el listado con sus pestañas y su extracto,
 * responder, comentar, los estados que no admiten escribir, el tope de comentarios, y editar y borrar lo propio.
 */
@IntegrationTest
public class PublicacionesIT {

	private final TestOrganizations organizations;
	private final Comunidad comunidad;
	private final JdbcTemplate jdbc;
	private final Oyente oyente;

	@Autowired
	PublicacionesIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			Oyente oyente) {
		this.organizations = organizations;
		this.comunidad = new Comunidad(accounts, http);
		this.jdbc = jdbc;
		this.oyente = oyente;
	}

	// --- Criterio 4: publicar ---

	/** Título de 255, cuerpo de 30.000 y 5 etiquetas: 201. */
	@Test
	@SuppressWarnings("unchecked")
	void una_pregunta_con_titulo_de_255_cuerpo_de_30000_y_5_etiquetas_se_publica() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);

		Map<String, Object> creada = body(publicar(curso.alumno(), foro, "t".repeat(255), "a".repeat(30_000),
				List.of("Java", "Spring", "Bases de Datos", "Árbol", "tdd")).expectStatus().isCreated());

		assertThat((String) creada.get("title")).hasSize(255);
		assertThat((String) creada.get("body")).hasSize(30_000);
		assertThat((String) creada.get("bodyHtml")).startsWith("<p>aaaa");
		assertThat(creada.get("tags")).isEqualTo(List.of("arbol", "bases-de-datos", "java", "spring", "tdd"));
		assertThat(creada).containsEntry("status", "OPEN").containsEntry("score", 0).containsEntry("myVote", 0)
				.containsEntry("hidden", false).containsEntry("answersCount", 0).containsEntry("commentsCount", 0)
				.containsEntry("forumId", foro.toString()).containsEntry("cohortId", curso.cohorte().id().toString());
		assertThat(creada.get("comments")).isEqualTo(List.of());
		assertThat((Map<String, Object>) creada.get("author")).containsEntry("id", curso.alumnoId().toString());
	}

	/** Título de 9 o de 256, cuerpo de 30.001 o 6 etiquetas: 400, y no queda nada guardado. */
	@Test
	void los_bordes_de_la_pregunta_son_400() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		RestTestClient alumno = curso.alumno();

		problema(publicar(alumno, foro, "t".repeat(9), CUERPO, List.of()), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(256), CUERPO, List.of()), 400, "validation-error");
		problema(publicar(alumno, foro, "         " + "t".repeat(9) + "      ", CUERPO, List.of()), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), "a".repeat(30_001), List.of()), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), "", List.of()), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), "   \n  ", List.of()), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), "con nul \0 adentro", List.of()), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), CUERPO, List.of("a", "b", "c", "d", "e", "f")), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), CUERPO, Collections.nCopies(21, "a")), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), CUERPO, Arrays.asList("a", null)), 400, "validation-error");
		problema(publicar(alumno, foro, "t".repeat(10), CUERPO, List.of("   ")), 400, "validation-error");
		problema(Comunidad.post(alumno, BASE + "/forums/{f}/posts", Map.of("body", CUERPO), foro), 400, "validation-error");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_post WHERE forum_id = ?", Integer.class, foro)).isZero();

		publicar(alumno, foro, "t".repeat(10), "x".repeat(30_000), List.of("a", "b", "c", "d", "e")).expectStatus().isCreated();
		publicar(alumno, foro, "t".repeat(255), "x", null).expectStatus().isCreated();
	}

	/** Una etiqueta de 50 caracteres después de normalizar pasa, también en hangul y con {@code İ}; una de 51, 400. */
	@Test
	void una_etiqueta_se_mide_despues_de_normalizar() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);

		publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("a".repeat(50))).expectStatus().isCreated();
		publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("한".repeat(50))).expectStatus().isCreated();
		publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("İ".repeat(50))).expectStatus().isCreated();
		problema(publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("a".repeat(51))), 400, "validation-error");
		problema(publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("한".repeat(51))), 400, "validation-error");
		problema(publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("İ".repeat(51))), 400, "validation-error");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_post WHERE forum_id = ?", Integer.class, foro))
				.isEqualTo(3);
	}

	/** Una etiqueta repetida en la misma publicación cuenta una vez, aunque cambie de mayúsculas, tildes o espacios. */
	@Test
	void una_etiqueta_repetida_cuenta_una_vez_y_se_cuenta_por_cohorte() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);

		Map<String, Object> creada = body(publicar(curso.alumno(), foro, "t".repeat(10), CUERPO,
				List.of("Java", "JAVA", " java ", "Árbol", "arbol")).expectStatus().isCreated());
		publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("java")).expectStatus().isCreated();

		assertThat(creada.get("tags")).isEqualTo(List.of("arbol", "java"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_tag WHERE cohort_id = ? AND name = 'java'",
				Integer.class, curso.cohorte().id())).isEqualTo(1);
		List<Map<String, Object>> etiquetas = Comunidad.list(Comunidad.get(curso.alumno(),
				BASE + "/cohorts/{c}/tags", curso.cohorte().id()).expectStatus().isOk());
		assertThat(etiquetas).containsExactly(mapa("name", "java", "count", 2), mapa("name", "arbol", "count", 1));
	}

	/** Dos publicaciones que estrenan la misma etiqueta a la vez: las dos se publican y la etiqueta es una sola. */
	@Test
	void dos_publicaciones_con_la_misma_etiqueta_nueva_a_la_vez_se_publican() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		int hilos = 6;
		ExecutorService pool = Executors.newFixedThreadPool(hilos);
		try {
			CountDownLatch salida = new CountDownLatch(1);
			List<Future<Integer>> pedidos = new ArrayList<>();
			for (int i = 0; i < hilos; i++) {
				pedidos.add(pool.submit(() -> {
					salida.await();
					return publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of("etiqueta-nueva"))
							.returnResult(String.class).getStatus().value();
				}));
			}
			salida.countDown();
			for (Future<Integer> pedido : pedidos) {
				assertThat(pedido.get(60, TimeUnit.SECONDS)).isEqualTo(201);
			}
		} finally {
			pool.shutdownNow();
		}

		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_tag WHERE cohort_id = ?", Integer.class,
				curso.cohorte().id())).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_post WHERE forum_id = ?", Integer.class, foro))
				.isEqualTo(hilos);
	}

	@Test
	void no_se_publica_sin_foro_ni_en_un_foro_archivado_ni_siendo_ajeno_a_la_cohorte() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta pendiente = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Pendiente");
		Comunidad.pendiente(pendiente.client(), curso.cohorte());
		Cuenta ajeno = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Ajeno");

		problema(publicar(curso.alumno(), UUID.randomUUID(), "t".repeat(10), CUERPO, List.of()), 404, "not-found");
		problema(publicar(pendiente.client(), foro, "t".repeat(10), CUERPO, List.of()), 403, "forbidden");
		problema(publicar(ajeno.client(), foro, "t".repeat(10), CUERPO, List.of()), 403, "forbidden");
		archivarForo(curso.docente(), foro).expectStatus().isOk();
		problema(publicar(curso.alumno(), foro, "t".repeat(10), CUERPO, List.of()), 409, "conflict");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_post WHERE forum_id = ?", Integer.class, foro)).isZero();
	}

	/** El personal y el docente de solo lectura también preguntan: cualquier miembro lo hace. */
	@Test
	void el_personal_tambien_publica() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta soloLectura = comunidad.docente(curso, "Lectura", "PROFESSOR_READ_ONLY");

		publicar(curso.docente(), foro, "t".repeat(10), CUERPO, List.of()).expectStatus().isCreated();
		publicar(soloLectura.client(), foro, "t".repeat(10), CUERPO, List.of()).expectStatus().isCreated();
		publicar(curso.escuela().as(Role.ADMIN), foro, "t".repeat(10), CUERPO, List.of()).expectStatus().isCreated();
	}

	// --- Listado ---

	@Test
	void el_listado_tiene_tres_pestanas_y_se_filtra_por_foro_y_etiqueta() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID foroA = foro(curso);
		UUID foroB = foro(curso);
		Cuenta otro = comunidad.alumno(curso, "Otro");
		UUID p1 = id(publicar(curso.alumno(), foroA, "Pregunta uno ........", CUERPO, List.of("java")).expectStatus().isCreated());
		UUID p2 = id(publicar(curso.alumno(), foroA, "Pregunta dos ........", CUERPO, List.of()).expectStatus().isCreated());
		UUID p3 = id(publicar(curso.alumno(), foroB, "Pregunta tres ......", CUERPO, List.of("Java")).expectStatus().isCreated());
		respuesta(otro.client(), p1);
		votarPublicacion(otro.client(), p2, 1).expectStatus().isOk();
		RestTestClient lector = curso.alumno();

		assertThat(ids(items(listado(lector, cohorte, "")))).containsExactly(p1, p3, p2);
		assertThat(ids(items(listado(lector, cohorte, "tab=RECENT")))).containsExactly(p1, p3, p2);
		assertThat(ids(items(listado(lector, cohorte, "tab=UNANSWERED")))).containsExactly(p3, p2);
		assertThat(ids(items(listado(lector, cohorte, "tab=POPULAR")))).containsExactly(p2, p1, p3);
		assertThat(ids(items(listado(lector, cohorte, "forumId=" + foroA)))).containsExactly(p1, p2);
		assertThat(ids(items(listado(lector, cohorte, "forumId=" + foroB + "&tab=POPULAR")))).containsExactly(p3);
		assertThat(ids(items(listado(lector, cohorte, "tag=java")))).containsExactly(p1, p3);
		assertThat(ids(items(listado(lector, cohorte, "tag=JAVA&forumId=" + foroA)))).containsExactly(p1);
		assertThat(items(listado(lector, cohorte, "tag=nunca-usada"))).isEmpty();
		assertThat(items(listado(lector, cohorte, "forumId=" + UUID.randomUUID()))).isEmpty();
	}

	@Test
	void el_listado_se_pagina_y_pide_paginas_validas() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID foro = foro(curso);
		List<UUID> creadas = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			creadas.add(pregunta(curso.alumno(), foro));
		}

		Map<String, Object> primera = body(listado(curso.alumno(), cohorte, "size=2&page=0").expectStatus().isOk());
		Map<String, Object> segunda = body(listado(curso.alumno(), cohorte, "size=2&page=1").expectStatus().isOk());

		assertThat(primera).containsEntry("totalItems", 3).containsEntry("size", 2).containsEntry("page", 0);
		assertThat(ids(items(listado(curso.alumno(), cohorte, "size=2&page=0")))).containsExactly(creadas.get(2), creadas.get(1));
		assertThat(ids(items(listado(curso.alumno(), cohorte, "size=2&page=1")))).containsExactly(creadas.get(0));
		assertThat(segunda).containsEntry("page", 1);
		assertThat(items(listado(curso.alumno(), cohorte, "size=2&page=5"))).isEmpty();
		problema(listado(curso.alumno(), cohorte, "size=0"), 400, "validation-error");
		problema(listado(curso.alumno(), cohorte, "size=101"), 400, "validation-error");
		problema(listado(curso.alumno(), cohorte, "page=-1"), 400, "validation-error");
		problema(listado(curso.alumno(), cohorte, "tab=NADA"), 400, "validation-error");
		problema(listado(curso.alumno(), cohorte, "forumId=no-es-un-uuid"), 400, "validation-error");
		problema(listado(curso.alumno(), cohorte, "tag=" + "a".repeat(201)), 400, "validation-error");
	}

	/** Criterio 14: el extracto del listado es texto plano de hasta 200 caracteres, sin marcas ni etiquetas. */
	@Test
	void el_extracto_del_listado_es_texto_plano_de_hasta_200_caracteres() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		String parrafo = "# Título grande\n\n**negrita** y *cursiva* con [un enlace](https://ejemplo.test/a) y `codigo` "
				+ "<b>html</b> <script>alert(1)</script> más texto de relleno.\n\n";
		String cuerpo = parrafo.repeat(30_000 / parrafo.length());
		assertThat(cuerpo.length()).isLessThanOrEqualTo(30_000).isGreaterThan(29_000);
		publicar(curso.alumno(), foro, "Con un cuerpo largo", cuerpo, List.of()).expectStatus().isCreated();

		Map<String, Object> fila = items(listado(curso.alumno(), curso.cohorte().id(), "")).get(0);

		String extracto = (String) fila.get("excerpt");
		assertThat(extracto.codePointCount(0, extracto.length())).isLessThanOrEqualTo(200).isGreaterThan(100);
		assertThat(extracto).startsWith("Título grande negrita y cursiva con un enlace")
				.doesNotContain("*", "#", "[", "]", "`", "<", ">", "https://");
	}

	// --- Criterio 5: respuestas y comentarios, con los eventos ---

	@Test
	@SuppressWarnings("unchecked")
	void el_hilo_muestra_la_respuesta_con_su_comentario_y_se_publican_los_eventos() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		Cuenta c = comunidad.alumno(curso, "Cabrera");
		UUID post = id(publicar(curso.alumno(), foro, "Una pregunta con respuestas", CUERPO, List.of()).expectStatus().isCreated());

		UUID answer = id(responder(b.client(), post, "Usá **recursión**.").expectStatus().isCreated());
		UUID sobreRespuesta = id(comentarRespuesta(c.client(), answer, "¿Y el caso base?").expectStatus().isCreated());
		UUID sobrePost = id(comentarPublicacion(c.client(), post, "Yo tengo la misma duda.").expectStatus().isCreated());

		Map<String, Object> thread = body(hilo(curso.alumno(), post).expectStatus().isOk());
		assertThat(thread).containsEntry("answersCount", 1).containsEntry("commentsCount", 1);
		List<Map<String, Object>> comentariosDelHilo = (List<Map<String, Object>>) thread.get("comments");
		assertThat(ids(comentariosDelHilo)).containsExactly(sobrePost);
		assertThat(comentariosDelHilo.get(0)).containsEntry("body", "Yo tengo la misma duda.");
		assertThat((String) comentariosDelHilo.get(0).get("bodyHtml")).isEqualTo("<p>Yo tengo la misma duda.</p>\n");

		Map<String, Object> pagina = body(respuestas(curso.alumno(), post).expectStatus().isOk());
		List<Map<String, Object>> respuestas = items(respuestas(curso.alumno(), post));
		assertThat(pagina).containsEntry("totalItems", 1);
		assertThat(respuestas).hasSize(1);
		Map<String, Object> primera = respuestas.get(0);
		assertThat(primera).containsEntry("id", answer.toString()).containsEntry("body", "Usá **recursión**.")
				.containsEntry("accepted", false).containsEntry("score", 0).containsEntry("commentsCount", 1);
		assertThat((String) primera.get("bodyHtml")).contains("<strong>recursión</strong>");
		assertThat(ids((List<Map<String, Object>>) primera.get("comments"))).containsExactly(sobreRespuesta);
		assertThat((Map<String, Object>) primera.get("author")).containsEntry("id", b.id().toString());

		assertThat(oyente.respuestasDe(post)).singleElement().satisfies(evento -> {
			assertThat(evento.answerId()).isEqualTo(answer);
			assertThat(evento.postAuthorId()).isEqualTo(curso.alumnoId());
			assertThat(evento.answerAuthorId()).isEqualTo(b.id());
			assertThat(evento.cohortId()).isEqualTo(curso.cohorte().id());
			assertThat(evento.organizationId()).isEqualTo(curso.escuela().id());
			assertThat(evento.postTitle()).isEqualTo("Una pregunta con respuestas");
			assertThat(evento.occurredAt()).isNotNull();
		});
		List<CommentPosted> comentariosPublicados = oyente.comentariosDe(post);
		assertThat(comentariosPublicados).extracting(CommentPosted::commentId).containsExactly(sobreRespuesta, sobrePost);
		assertThat(comentariosPublicados.get(0)).satisfies(evento -> {
			assertThat(evento.targetType()).isEqualTo(ContentType.ANSWER);
			assertThat(evento.targetAuthorId()).isEqualTo(b.id());
			assertThat(evento.commentAuthorId()).isEqualTo(c.id());
		});
		assertThat(comentariosPublicados.get(1)).satisfies(evento -> {
			assertThat(evento.targetType()).isEqualTo(ContentType.POST);
			assertThat(evento.targetAuthorId()).isEqualTo(curso.alumnoId());
		});
	}

	@Test
	void una_respuesta_sube_la_publicacion_en_el_listado_y_un_comentario_no() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		UUID vieja = pregunta(curso.alumno(), foro);
		UUID nueva = pregunta(curso.alumno(), foro);
		assertThat(ids(items(listado(curso.alumno(), curso.cohorte().id(), "")))).containsExactly(nueva, vieja);

		comentarPublicacion(curso.docente(), vieja, "Un comentario").expectStatus().isCreated();
		assertThat(ids(items(listado(curso.alumno(), curso.cohorte().id(), "")))).containsExactly(nueva, vieja);
		respuesta(curso.docente(), vieja);

		assertThat(ids(items(listado(curso.alumno(), curso.cohorte().id(), "")))).containsExactly(vieja, nueva);
	}

	@Test
	void las_respuestas_vienen_con_la_aceptada_primero_y_despues_por_puntaje() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		Cuenta c = comunidad.alumno(curso, "Cabrera");
		UUID post = pregunta(curso.alumno(), foro);
		UUID a1 = respuesta(b.client(), post);
		UUID a2 = respuesta(c.client(), post);
		UUID a3 = respuesta(b.client(), post);
		Comunidad.votarRespuesta(c.client(), a3, 1).expectStatus().isOk();
		Comunidad.votarRespuesta(curso.alumno(), a2, 1).expectStatus().isOk();
		Comunidad.votarRespuesta(b.client(), a2, 1).expectStatus().isOk();

		assertThat(ids(items(respuestas(curso.alumno(), post)))).containsExactly(a2, a3, a1);
		aceptar(curso.alumno(), a1).expectStatus().isOk();

		assertThat(ids(items(respuestas(curso.alumno(), post)))).containsExactly(a1, a2, a3);
		assertThat(items(respuestas(curso.alumno(), post)).get(0)).containsEntry("accepted", true);
		assertThat(oyente.aceptadasDe(post)).hasSize(1);
	}

	// --- Criterio 6: estados que no reciben ---

	@Test
	void una_publicacion_cerrada_no_recibe_respuestas_pero_si_comentarios_y_votos() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		Cuenta b = comunidad.alumno(curso, "Beltran");
		jdbc.update("UPDATE community_post SET status = 'CLOSED' WHERE id = ?", post);

		problemaConEstado(responder(b.client(), post, "tarde"), "CLOSED");

		comentarPublicacion(b.client(), post, "sigue abierta a comentarios").expectStatus().isCreated();
		votarPublicacion(b.client(), post, 1).expectStatus().isOk();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_answer WHERE post_id = ?", Integer.class, post)).isZero();
	}

	@Test
	void una_publicacion_bloqueada_no_recibe_respuestas_comentarios_ni_votos() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID answer = respuesta(b.client(), post);
		jdbc.update("UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?", post);

		problemaConEstado(responder(b.client(), post, "tarde"), "LOCKED");
		problemaConEstado(comentarPublicacion(b.client(), post, "tarde"), "LOCKED");
		problemaConEstado(comentarRespuesta(b.client(), answer, "tarde"), "LOCKED");
		problemaConEstado(votarPublicacion(b.client(), post, 1), "LOCKED");
		problemaConEstado(Comunidad.votarRespuesta(curso.alumno(), answer, 1), "LOCKED");

		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_answer WHERE post_id = ?", Integer.class, post)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_comment WHERE post_id = ?", Integer.class, post)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id IN (?, ?)", Integer.class, post, answer)).isZero();
		hilo(b.client(), post).expectStatus().isOk();
		respuestas(b.client(), post).expectStatus().isOk();
	}

	/** Su autor no edita una publicación bloqueada, ni sus respuestas y comentarios; la borra quien la escribió. */
	@Test
	void una_publicacion_bloqueada_no_se_edita() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID answer = respuesta(b.client(), post);
		UUID comment = id(comentarRespuesta(b.client(), answer, "mío").expectStatus().isCreated());
		jdbc.update("UPDATE community_post SET status = 'LOCKED', status_before_lock = 'OPEN' WHERE id = ?", post);

		problema(editar(curso.alumno(), BASE + "/posts/{id}", Map.of("title", "Otro título nuevo"), post), 409, "conflict");
		problema(editar(b.client(), BASE + "/answers/{id}", Map.of("body", "editado"), answer), 409, "conflict");
		problema(editar(b.client(), BASE + "/comments/{id}", Map.of("body", "editado"), comment), 409, "conflict");
		problema(borrar(b.client(), BASE + "/answers/{id}", answer), 409, "conflict");
		problema(borrar(b.client(), BASE + "/comments/{id}", comment), 409, "conflict");
		borrar(curso.alumno(), BASE + "/posts/{id}", post).expectStatus().isNoContent();
	}

	// --- Criterio 7: tope de comentarios ---

	@Test
	void el_comentario_101_de_una_publicacion_es_409() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID primero = null;
		for (int i = 0; i < 100; i++) {
			UUID creado = id(comentarPublicacion(curso.alumno(), post, "comentario " + i).expectStatus().isCreated());
			primero = primero == null ? creado : primero;
		}

		comentarPublicacion(curso.docente(), post, "el 101").expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(Comunidad.PROBLEM + "community-limit").jsonPath("$.limit").isEqualTo(100);
		borrar(curso.alumno(), BASE + "/comments/{id}", primero).expectStatus().isNoContent();
		comentarPublicacion(curso.docente(), post, "ahora sí").expectStatus().isCreated();

		assertThat(jdbc.queryForObject("SELECT comments_count FROM community_post WHERE id = ?", Integer.class, post)).isEqualTo(100);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_comment WHERE post_id = ? AND NOT deleted",
				Integer.class, post)).isEqualTo(100);
	}

	@Test
	void el_comentario_101_de_una_respuesta_es_409_y_cada_una_tiene_su_tope() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		UUID otra = respuesta(curso.docente(), post);
		for (int i = 0; i < 100; i++) {
			comentarRespuesta(curso.alumno(), answer, "comentario " + i).expectStatus().isCreated();
		}

		problema(comentarRespuesta(curso.alumno(), answer, "el 101"), 409, "community-limit");

		comentarRespuesta(curso.alumno(), otra, "la otra tiene lugar").expectStatus().isCreated();
		comentarPublicacion(curso.alumno(), post, "y la publicación también").expectStatus().isCreated();
	}

	/** Dos comentarios a la vez cuando falta un lugar: solo uno entra. */
	@Test
	void dos_comentarios_a_la_vez_con_un_solo_lugar_dejan_pasar_uno() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		for (int i = 0; i < 99; i++) {
			comentarPublicacion(curso.alumno(), post, "comentario " + i).expectStatus().isCreated();
		}
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			CountDownLatch salida = new CountDownLatch(1);
			List<Future<Integer>> pedidos = new ArrayList<>();
			for (RestTestClient quien : List.of(curso.alumno(), curso.docente())) {
				pedidos.add(pool.submit(() -> {
					salida.await();
					return comentarPublicacion(quien, post, "el último lugar").returnResult(String.class).getStatus().value();
				}));
			}
			salida.countDown();
			List<Integer> estados = new ArrayList<>();
			for (Future<Integer> pedido : pedidos) {
				estados.add(pedido.get(30, TimeUnit.SECONDS));
			}
			assertThat(estados).containsExactlyInAnyOrder(201, 409);
		} finally {
			pool.shutdownNow();
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_comment WHERE post_id = ?", Integer.class, post)).isEqualTo(100);
	}

	// --- Criterio 8: editar y borrar lo propio ---

	@Test
	@SuppressWarnings("unchecked")
	void el_autor_edita_su_publicacion_y_otro_alumno_o_un_docente_reciben_403() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = id(publicar(curso.alumno(), foro, "Titulo original", CUERPO, List.of("java", "spring")).expectStatus().isCreated());

		Map<String, Object> editada = body(editar(curso.alumno(), BASE + "/posts/{id}",
				mapa("title", "Título nuevo del autor", "body", "Cuerpo **nuevo**", "tags", List.of("Spring", "Docker")), post)
				.expectStatus().isOk());

		assertThat(editada).containsEntry("title", "Título nuevo del autor").containsEntry("body", "Cuerpo **nuevo**");
		assertThat((String) editada.get("bodyHtml")).contains("<strong>nuevo</strong>");
		assertThat(editada.get("tags")).isEqualTo(List.of("docker", "spring"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_post_tag WHERE post_id = ?", Integer.class, post)).isEqualTo(2);
		problema(editar(b.client(), BASE + "/posts/{id}", Map.of("title", "Título ajeno que se cuela"), post), 403, "forbidden");
		problema(editar(curso.docente(), BASE + "/posts/{id}", Map.of("title", "Título del docente aquí"), post), 403, "forbidden");
		problema(editar(curso.alumno(), BASE + "/posts/{id}", Map.of(), post), 400, "validation-error");
		problema(editar(curso.alumno(), BASE + "/posts/{id}", Map.of("title", "corto"), post), 400, "validation-error");
		Map<String, Object> soloCuerpo = body(editar(curso.alumno(), BASE + "/posts/{id}", Map.of("body", "solo el cuerpo"), post)
				.expectStatus().isOk());
		assertThat(soloCuerpo).containsEntry("title", "Título nuevo del autor");
		assertThat(soloCuerpo.get("tags")).isEqualTo(List.of("docker", "spring"));
		Map<String, Object> sinEtiquetas = body(editar(curso.alumno(), BASE + "/posts/{id}", mapa("tags", List.of()), post)
				.expectStatus().isOk());
		assertThat(sinEtiquetas.get("tags")).isEqualTo(List.of());
		assertThat(jdbc.queryForObject("SELECT title FROM community_post WHERE id = ?", String.class, post)).isEqualTo("Título nuevo del autor");
	}

	@Test
	void el_autor_edita_y_borra_su_respuesta_y_su_comentario_y_los_demas_reciben_403() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		Cuenta c = comunidad.alumno(curso, "Cabrera");
		UUID post = pregunta(curso.alumno(), foro);
		UUID answer = respuesta(b.client(), post);
		UUID comment = id(comentarRespuesta(c.client(), answer, "mío").expectStatus().isCreated());

		Map<String, Object> editada = body(editar(b.client(), BASE + "/answers/{id}", Map.of("body", "Mejor **así**"), answer)
				.expectStatus().isOk());
		Map<String, Object> comentarioEditado = body(editar(c.client(), BASE + "/comments/{id}", Map.of("body", "mío, editado"), comment)
				.expectStatus().isOk());

		assertThat((String) editada.get("bodyHtml")).contains("<strong>así</strong>");
		assertThat(comentarioEditado).containsEntry("body", "mío, editado");
		for (RestTestClient otro : List.of(curso.alumno(), curso.docente(), c.client())) {
			problema(editar(otro, BASE + "/answers/{id}", Map.of("body", "ajeno"), answer), 403, "forbidden");
			problema(borrar(otro, BASE + "/answers/{id}", answer), 403, "forbidden");
		}
		for (RestTestClient otro : List.of(curso.alumno(), curso.docente(), b.client())) {
			problema(editar(otro, BASE + "/comments/{id}", Map.of("body", "ajeno"), comment), 403, "forbidden");
			problema(borrar(otro, BASE + "/comments/{id}", comment), 403, "forbidden");
		}
		problema(editar(b.client(), BASE + "/answers/{id}", Map.of("body", ""), answer), 400, "validation-error");
		problema(editar(c.client(), BASE + "/comments/{id}", Map.of("body", "x".repeat(1_001)), comment), 400, "validation-error");
		editar(c.client(), BASE + "/comments/{id}", Map.of("body", "x".repeat(1_000)), comment).expectStatus().isOk();
		assertThat(jdbc.queryForObject("SELECT body FROM community_answer WHERE id = ?", String.class, answer)).isEqualTo("Mejor **así**");
	}

	/** Lo borrado no aparece en el listado ni en el hilo, y deja de contar. */
	@Test
	void lo_borrado_no_aparece_en_el_listado_ni_en_el_hilo() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro);
		UUID otra = pregunta(curso.alumno(), foro);
		UUID answer = respuesta(b.client(), post);
		comentarRespuesta(curso.alumno(), answer, "bajo la respuesta").expectStatus().isCreated();
		UUID delPost = id(comentarPublicacion(curso.alumno(), post, "bajo la publicación").expectStatus().isCreated());
		aceptar(curso.alumno(), answer).expectStatus().isOk();

		borrar(curso.alumno(), BASE + "/comments/{id}", delPost).expectStatus().isNoContent();
		borrar(b.client(), BASE + "/answers/{id}", answer).expectStatus().isNoContent();

		Map<String, Object> hilo = body(hilo(curso.alumno(), post).expectStatus().isOk());
		assertThat(hilo).containsEntry("answersCount", 0).containsEntry("commentsCount", 0).containsEntry("acceptedAnswerId", null);
		assertThat(hilo.get("comments")).isEqualTo(List.of());
		assertThat(items(respuestas(curso.alumno(), post))).isEmpty();
		problema(editar(b.client(), BASE + "/answers/{id}", Map.of("body", "otra vez"), answer), 404, "not-found");
		problema(borrar(b.client(), BASE + "/answers/{id}", answer), 404, "not-found");
		problema(comentarRespuesta(curso.alumno(), answer, "sobre una borrada"), 404, "not-found");

		borrar(curso.alumno(), BASE + "/posts/{id}", post).expectStatus().isNoContent();

		assertThat(ids(items(listado(curso.alumno(), curso.cohorte().id(), "")))).containsExactly(otra);
		problema(hilo(curso.alumno(), post), 404, "not-found");
		problema(respuestas(curso.alumno(), post), 404, "not-found");
		problema(responder(b.client(), post, "a una borrada"), 404, "not-found");
		problema(borrar(curso.alumno(), BASE + "/posts/{id}", post), 404, "not-found");
		problema(editar(curso.alumno(), BASE + "/posts/{id}", Map.of("body", "x"), post), 404, "not-found");
		assertThat(jdbc.queryForObject("SELECT deleted FROM community_post WHERE id = ?", Boolean.class, post)).isTrue();
	}

	// --- Lo oculto se ve solo para su autor y para quien modera (moderar es de T5) ---

	@Test
	@SuppressWarnings("unchecked")
	void lo_oculto_lo_ven_su_autor_y_quien_modera_y_los_demas_no() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		Cuenta c = comunidad.alumno(curso, "Cabrera");
		UUID visible = pregunta(curso.alumno(), foro);
		UUID oculta = pregunta(b.client(), foro);
		UUID respuestaOculta = respuesta(b.client(), visible);
		UUID respuestaVisible = respuesta(c.client(), visible);
		UUID comentarioOculto = id(comentarPublicacion(b.client(), visible, "oculto").expectStatus().isCreated());
		jdbc.update("UPDATE community_post SET hidden = true WHERE id = ?", oculta);
		jdbc.update("UPDATE community_answer SET hidden = true WHERE id = ?", respuestaOculta);
		jdbc.update("UPDATE community_comment SET hidden = true WHERE id = ?", comentarioOculto);
		UUID cohorte = curso.cohorte().id();

		assertThat(ids(items(listado(curso.alumno(), cohorte, "")))).containsExactly(visible);
		assertThat(ids(items(listado(c.client(), cohorte, "")))).containsExactly(visible);
		assertThat(ids(items(listado(b.client(), cohorte, "")))).containsExactlyInAnyOrder(visible, oculta);
		assertThat(ids(items(listado(curso.docente(), cohorte, "")))).containsExactlyInAnyOrder(visible, oculta);
		assertThat(items(listado(b.client(), cohorte, "")).stream().filter(f -> oculta.toString().equals(f.get("id")))
				.findFirst().orElseThrow()).containsEntry("hidden", true);
		problema(hilo(curso.alumno(), oculta), 404, "not-found");
		problema(responder(curso.alumno(), oculta, "a una oculta"), 404, "not-found");
		assertThat(body(hilo(b.client(), oculta).expectStatus().isOk())).containsEntry("hidden", true);
		hilo(curso.docente(), oculta).expectStatus().isOk();

		assertThat(ids(items(respuestas(curso.alumno(), visible)))).containsExactly(respuestaVisible);
		assertThat(ids(items(respuestas(b.client(), visible)))).containsExactlyInAnyOrder(respuestaVisible, respuestaOculta);
		assertThat(ids(items(respuestas(curso.docente(), visible)))).containsExactlyInAnyOrder(respuestaVisible, respuestaOculta);
		problema(votarPublicacion(curso.alumno(), oculta, 1), 404, "not-found");
		problema(comentarRespuesta(curso.alumno(), respuestaOculta, "a una oculta"), 404, "not-found");
		assertThat((List<?>) body(hilo(curso.alumno(), visible).expectStatus().isOk()).get("comments")).isEmpty();
		assertThat(ids((List<Map<String, Object>>) body(hilo(b.client(), visible).expectStatus().isOk()).get("comments")))
				.containsExactly(comentarioOculto);
		assertThat(ids((List<Map<String, Object>>) body(hilo(curso.docente(), visible).expectStatus().isOk()).get("comments")))
				.containsExactly(comentarioOculto);
	}

	/** Lo que la moderación ocultó, su autor no lo edita ni lo borra: 409. */
	@Test
	void lo_oculto_no_se_edita_ni_se_borra() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		jdbc.update("UPDATE community_post SET hidden = true WHERE id = ?", post);

		problema(editar(curso.alumno(), BASE + "/posts/{id}", Map.of("body", "cambio"), post), 409, "conflict");
		problema(borrar(curso.alumno(), BASE + "/posts/{id}", post), 409, "conflict");
	}

	// --- Foro archivado ---

	/** Un foro archivado no recibe nada nuevo (como el viejo, {@code AnswerGuards.java:172-176}); lo que tiene se lee. */
	@Test
	void en_un_foro_archivado_no_se_escribe_y_lo_que_tiene_se_lee() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro);
		UUID answer = respuesta(b.client(), post);
		UUID comment = id(comentarPublicacion(b.client(), post, "uno").expectStatus().isCreated());
		archivarForo(curso.docente(), foro).expectStatus().isOk();

		problema(responder(b.client(), post, "tarde"), 409, "conflict");
		problema(comentarPublicacion(b.client(), post, "tarde"), 409, "conflict");
		problema(comentarRespuesta(b.client(), answer, "tarde"), 409, "conflict");
		problema(votarPublicacion(b.client(), post, 1), 409, "conflict");
		problema(Comunidad.votarRespuesta(curso.alumno(), answer, 1), 409, "conflict");
		problema(aceptar(curso.alumno(), answer), 409, "conflict");
		problema(editar(curso.alumno(), BASE + "/posts/{id}", Map.of("body", "cambio"), post), 409, "conflict");
		problema(editar(b.client(), BASE + "/answers/{id}", Map.of("body", "cambio"), answer), 409, "conflict");
		problema(editar(b.client(), BASE + "/comments/{id}", Map.of("body", "cambio"), comment), 409, "conflict");
		problema(borrar(b.client(), BASE + "/comments/{id}", comment), 409, "conflict");
		problema(borrar(b.client(), BASE + "/answers/{id}", answer), 409, "conflict");
		problema(borrar(curso.alumno(), BASE + "/posts/{id}", post), 409, "conflict");

		hilo(b.client(), post).expectStatus().isOk();
		assertThat(items(respuestas(b.client(), post))).hasSize(1);
		assertThat(ids(items(listado(b.client(), curso.cohorte().id(), "")))).containsExactly(post);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id IN (?, ?)", Integer.class, post, answer)).isZero();
	}

	// --- Acceso ---

	@Test
	void quien_no_es_de_la_comunidad_no_lee_ni_escribe() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		UUID post = pregunta(curso.alumno(), foro);
		Cuenta ajeno = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Ajeno");
		Cuenta pendiente = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Pendiente");
		Comunidad.pendiente(pendiente.client(), curso.cohorte());
		Comunidad.Cohorte enBorrador = Comunidad.cohorteEnBorrador(curso.docente());

		for (RestTestClient quien : List.of(ajeno.client(), pendiente.client())) {
			problema(hilo(quien, post), 403, "forbidden");
			problema(respuestas(quien, post), 403, "forbidden");
			problema(listado(quien, curso.cohorte().id(), ""), 403, "forbidden");
			problema(responder(quien, post, "hola"), 403, "forbidden");
			problema(comentarPublicacion(quien, post, "hola"), 403, "forbidden");
			problema(votarPublicacion(quien, post, 1), 403, "forbidden");
		}
		problema(listado(curso.alumno(), enBorrador.id(), ""), 404, "not-found");
		problema(hilo(curso.alumno(), UUID.randomUUID()), 404, "not-found");
		problema(Comunidad.get(ajeno.client(), BASE + "/cohorts/{c}/tags", curso.cohorte().id()), 403, "forbidden");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_answer WHERE post_id = ?", Integer.class, post)).isZero();
	}

	/** El nombre de quien escribió sale de {@code identity}; el listado trae el de cada autor. */
	@Test
	@SuppressWarnings("unchecked")
	void el_listado_trae_el_nombre_de_cada_autor() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Cuenta b = comunidad.alumno(curso, "Beltran");
		pregunta(b.client(), foro);

		Map<String, Object> autor = (Map<String, Object>) items(listado(curso.alumno(), curso.cohorte().id(), "")).get(0).get("author");

		assertThat(autor).containsEntry("id", b.id().toString()).containsEntry("firstNames", "Otra").containsEntry("lastNames", "Beltran");
	}

	private static void problemaConEstado(RestTestClient.ResponseSpec respuesta, String estado) {
		respuesta.expectStatus().isEqualTo(409).expectBody().jsonPath("$.type")
				.isEqualTo(Comunidad.PROBLEM + "post-not-open").jsonPath("$.status").isEqualTo(estado);
	}

	/**
	 * Registra los eventos de {@code community} que llegan después del commit, como los recibiría otro módulo. Es un
	 * bean de {@code PostgresTestConfiguration}.
	 */
	public static final class Oyente {

		private final List<AnswerPosted> respuestas = new CopyOnWriteArrayList<>();
		private final List<CommentPosted> comentarios = new CopyOnWriteArrayList<>();
		private final List<AnswerAccepted> aceptadas = new CopyOnWriteArrayList<>();
		private final List<ContentValidated> validadas = new CopyOnWriteArrayList<>();
		private final List<ContentHidden> ocultadas = new CopyOnWriteArrayList<>();
		private final List<ReportCreated> reportes = new CopyOnWriteArrayList<>();
		private final List<ReportResolved> resueltos = new CopyOnWriteArrayList<>();

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(AnswerPosted event) {
			respuestas.add(event);
		}

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(CommentPosted event) {
			comentarios.add(event);
		}

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(AnswerAccepted event) {
			aceptadas.add(event);
		}

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(ContentValidated event) {
			validadas.add(event);
		}

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(ContentHidden event) {
			ocultadas.add(event);
		}

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(ReportCreated event) {
			reportes.add(event);
		}

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(ReportResolved event) {
			resueltos.add(event);
		}

		/** Las respuestas publicadas en esa publicación, en el orden en que llegaron. */
		public List<AnswerPosted> respuestasDe(UUID postId) {
			return respuestas.stream().filter(event -> postId.equals(event.postId())).toList();
		}

		public List<CommentPosted> comentariosDe(UUID postId) {
			return comentarios.stream().filter(event -> postId.equals(event.postId())).toList();
		}

		public List<AnswerAccepted> aceptadasDe(UUID postId) {
			return aceptadas.stream().filter(event -> postId.equals(event.postId())).toList();
		}

		public List<ContentValidated> validadasDe(UUID postId) {
			return validadas.stream().filter(event -> postId.equals(event.postId())).toList();
		}

		public List<ContentHidden> ocultadasDe(UUID postId) {
			return ocultadas.stream().filter(event -> postId.equals(event.postId())).toList();
		}

		public List<ReportCreated> reportesDe(UUID postId) {
			return reportes.stream().filter(event -> postId.equals(event.postId())).toList();
		}

		public List<ReportResolved> resueltosDe(UUID postId) {
			return resueltos.stream().filter(event -> postId.equals(event.postId())).toList();
		}
	}
}
