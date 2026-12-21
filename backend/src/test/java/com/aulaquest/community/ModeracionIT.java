package com.aulaquest.community;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.community.Comunidad.Cuenta;
import com.aulaquest.community.Comunidad.Curso;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.community.Comunidad.body;
import static com.aulaquest.community.Comunidad.comentarPublicacion;
import static com.aulaquest.community.Comunidad.comentarRespuesta;
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.hilo;
import static com.aulaquest.community.Comunidad.id;
import static com.aulaquest.community.Comunidad.ids;
import static com.aulaquest.community.Comunidad.items;
import static com.aulaquest.community.Comunidad.listado;
import static com.aulaquest.community.Comunidad.moderar;
import static com.aulaquest.community.Comunidad.ocultar;
import static com.aulaquest.community.Comunidad.pregunta;
import static com.aulaquest.community.Comunidad.problema;
import static com.aulaquest.community.Comunidad.quitarSello;
import static com.aulaquest.community.Comunidad.registro;
import static com.aulaquest.community.Comunidad.respuesta;
import static com.aulaquest.community.Comunidad.respuestas;
import static com.aulaquest.community.Comunidad.simultaneos;
import static com.aulaquest.community.Comunidad.texto;
import static com.aulaquest.community.Comunidad.validar;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 15, 16 y 19: ocultar y restaurar con motivo, quién puede moderar, el registro de moderación, cerrar y
 * bloquear, y el sello docente. Las carreras de las acciones que repiten el mismo pedido (ocultar dos veces, validar
 * dos veces) dejan una sola línea en el registro y un solo evento.
 */
@IntegrationTest
class ModeracionIT {

	private final TestOrganizations organizations;
	private final Comunidad comunidad;
	private final JdbcTemplate jdbc;
	private final PublicacionesIT.Oyente oyente;

	@Autowired
	ModeracionIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			PublicacionesIT.Oyente oyente) {
		this.organizations = organizations;
		this.comunidad = new Comunidad(accounts, http);
		this.jdbc = jdbc;
		this.oyente = oyente;
	}

	// --- Criterio 15: ocultar y restaurar ---

	/**
	 * El docente oculta una respuesta con motivo: deja de verse para los demás alumnos, su autor la ve marcada, queda
	 * en el registro y se publica {@code ContentHidden}; restaurarla la vuelve a mostrar.
	 */
	@Test
	@SuppressWarnings("unchecked")
	void el_docente_oculta_una_respuesta_la_ve_su_autor_marcada_y_restaurarla_la_muestra() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta autor = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(autor.client(), post);

		Map<String, Object> hecho = body(moderar(curso.docente(), "answers", answer, "HIDE", "  Fuera de tema  ")
				.expectStatus().isOk());

		assertThat(hecho).containsEntry("targetType", "ANSWER").containsEntry("action", "HIDE")
				.containsEntry("hidden", true).containsKey("actionId");
		assertThat(ids(items(respuestas(curso.alumno(), post)))).as("otro alumno ya no la ve").doesNotContain(answer);
		List<Map<String, Object>> deSuAutor = items(respuestas(autor.client(), post));
		assertThat(ids(deSuAutor)).as("su autor la ve").contains(answer);
		assertThat(deSuAutor.stream().filter(fila -> answer.toString().equals(fila.get("id"))).findFirst().orElseThrow())
				.containsEntry("hidden", true);
		assertThat(ids(items(respuestas(curso.docente(), post)))).contains(answer);

		List<Map<String, Object>> filas = items(registro(curso.docente(), curso.cohorte().id(), ""));
		assertThat(filas).singleElement().satisfies(fila -> {
			assertThat(fila).containsEntry("action", "HIDE").containsEntry("targetType", "ANSWER")
					.containsEntry("targetId", answer.toString()).containsEntry("reason", "Fuera de tema")
					.containsEntry("id", hecho.get("actionId")).containsEntry("postId", post.toString());
			assertThat((Map<String, Object>) fila.get("actor")).containsEntry("id",
					jdbc.queryForObject("SELECT actor_id FROM community_moderation_action WHERE target_id = ?", String.class,
							answer));
		});
		assertThat(oyente.ocultadasDe(post)).singleElement().satisfies(evento -> {
			assertThat(evento.contentId()).isEqualTo(answer);
			assertThat(evento.authorId()).isEqualTo(autor.id());
			assertThat(evento.reason()).isEqualTo("Fuera de tema");
			assertThat(evento.moderationActionId()).hasToString((String) hecho.get("actionId"));
			assertThat(evento.hiddenBy()).isNotEqualTo(autor.id());
		});

		Map<String, Object> restaurada = body(moderar(curso.docente(), "answers", answer, "RESTORE", null).expectStatus()
				.isOk());
		assertThat(restaurada).containsEntry("hidden", false);
		assertThat(ids(items(respuestas(curso.alumno(), post)))).contains(answer);
		assertThat(items(registro(curso.docente(), curso.cohorte().id(), "")).stream().map(fila -> fila.get("action")))
				.containsExactly("RESTORE", "HIDE");
		assertThat(oyente.ocultadasDe(post)).as("restaurar no publica nada").hasSize(1);
	}

	/** Ocultar sin motivo o con 501 caracteres es 400 y no cambia nada; con 500 pasa; restaurar no lo pide. */
	@Test
	void ocultar_pide_motivo_de_hasta_500_y_restaurar_no_lo_pide() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);

		problema(moderar(curso.docente(), "answers", answer, "HIDE", null), 400, "validation-error");
		problema(moderar(curso.docente(), "answers", answer, "HIDE", "   "), 400, "validation-error");
		problema(moderar(curso.docente(), "answers", answer, "HIDE", texto(501)), 400, "validation-error");
		problema(moderar(curso.docente(), "answers", answer, "HIDE", "a\u0000b"), 400, "validation-error");
		problema(moderar(curso.docente(), "answers", answer, null, "motivo"), 400, "validation-error");
		assertThat(jdbc.queryForObject("SELECT hidden FROM community_answer WHERE id = ?", Boolean.class, answer)).isFalse();
		assertThat(registros(answer)).isZero();

		moderar(curso.docente(), "answers", answer, "HIDE", texto(500)).expectStatus().isOk();
		assertThat(jdbc.queryForObject("SELECT char_length(reason) FROM community_moderation_action WHERE target_id = ?",
				Integer.class, answer)).isEqualTo(500);
		moderar(curso.docente(), "answers", answer, "RESTORE", null).expectStatus().isOk();
		assertThat(registros(answer)).isEqualTo(2);
	}

	/** Lo oculto sale del listado, del hilo y de las etiquetas más usadas, menos para su autor y para quien modera. */
	@Test
	void una_publicacion_oculta_sale_del_listado_y_del_hilo_menos_para_su_autor_y_el_personal() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta otro = comunidad.alumno(curso, "Beltran");
		UUID foro = foro(curso);
		UUID oculta = id(Comunidad.publicar(curso.alumno(), foro, "Una pregunta que se va a ocultar", Comunidad.CUERPO,
				List.of("solo-esta")).expectStatus().isCreated());
		UUID visible = pregunta(otro.client(), foro);

		ocultar(curso.docente(), "posts", oculta).expectStatus().isOk();

		assertThat(ids(items(listado(otro.client(), curso.cohorte().id(), "")))).containsExactly(visible);
		assertThat(ids(items(listado(curso.alumno(), curso.cohorte().id(), "")))).as("su autor").contains(oculta, visible);
		assertThat(items(listado(curso.alumno(), curso.cohorte().id(), "")).stream()
				.filter(fila -> oculta.toString().equals(fila.get("id"))).findFirst().orElseThrow())
				.containsEntry("hidden", true);
		assertThat(ids(items(listado(curso.docente(), curso.cohorte().id(), "")))).contains(oculta, visible);
		hilo(otro.client(), oculta).expectStatus().isNotFound();
		hilo(curso.alumno(), oculta).expectStatus().isOk();
		hilo(curso.docente(), oculta).expectStatus().isOk();
		assertThat(Comunidad.list(Comunidad.get(otro.client(), Comunidad.BASE + "/cohorts/{id}/tags", curso.cohorte().id())
				.expectStatus().isOk())).as("la etiqueta de lo oculto no cuenta").isEmpty();

		moderar(curso.docente(), "posts", oculta, "RESTORE", null).expectStatus().isOk();
		assertThat(ids(items(listado(otro.client(), curso.cohorte().id(), "")))).contains(oculta, visible);
	}

	/** Un comentario oculto sale del hilo de los demás y lo ve su autor. */
	@Test
	@SuppressWarnings("unchecked")
	void un_comentario_oculto_sale_del_hilo_menos_para_su_autor_y_el_personal() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta otro = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		UUID enPublicacion = id(comentarPublicacion(otro.client(), post, "comentario uno").expectStatus().isCreated());
		UUID enRespuesta = id(comentarRespuesta(otro.client(), answer, "comentario dos").expectStatus().isCreated());

		ocultar(curso.docente(), "comments", enPublicacion).expectStatus().isOk();
		ocultar(curso.docente(), "comments", enRespuesta).expectStatus().isOk();

		assertThat(comentariosDelHilo(curso.alumno(), post)).isEmpty();
		assertThat(comentariosDelHilo(otro.client(), post)).containsExactly(enPublicacion);
		assertThat(comentariosDelHilo(curso.docente(), post)).containsExactly(enPublicacion);
		List<Map<String, Object>> filas = items(respuestas(curso.alumno(), post));
		assertThat((List<Object>) filas.get(0).get("comments")).isEmpty();
		assertThat((List<Object>) items(respuestas(otro.client(), post)).get(0).get("comments")).hasSize(1);
		assertThat(jdbc.queryForObject("SELECT comments_count FROM community_post WHERE id = ?", Integer.class, post))
				.as("ocultar no libera el lugar del tope").isEqualTo(1);
	}

	/** Lo oculto no se vuelve a ocultar ni lo visible se restaura (409): no deja otra línea ni otro evento. */
	@Test
	void ocultar_lo_oculto_o_restaurar_lo_visible_es_409_y_no_deja_rastro() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		UUID comment = id(comentarPublicacion(curso.alumno(), post, "un comentario").expectStatus().isCreated());
		Map<String, UUID> cosas = Map.of("posts", post, "answers", answer, "comments", comment);

		cosas.forEach((tipo, cosa) -> {
			problema(moderar(curso.docente(), tipo, cosa, "RESTORE", null), 409, "conflict");
			ocultar(curso.docente(), tipo, cosa).expectStatus().isOk();
			problema(ocultar(curso.docente(), tipo, cosa), 409, "conflict");
			moderar(curso.docente(), tipo, cosa, "RESTORE", null).expectStatus().isOk();
		});

		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE post_id = ?", Integer.class,
				post)).as("tres ocultar y tres restaurar").isEqualTo(6);
		assertThat(oyente.ocultadasDe(post)).hasSize(3);
	}

	/** Lo borrado no se modera, ni los comentarios de una respuesta borrada (404). */
	@Test
	void lo_borrado_no_se_modera_ni_lo_que_cuelga_de_una_respuesta_borrada() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta otro = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(otro.client(), post);
		UUID comment = id(comentarRespuesta(curso.alumno(), answer, "un comentario").expectStatus().isCreated());
		UUID sola = respuesta(otro.client(), post);
		Comunidad.borrar(otro.client(), Comunidad.BASE + "/answers/{id}", sola).expectStatus().isNoContent();
		Comunidad.borrar(otro.client(), Comunidad.BASE + "/answers/{id}", answer).expectStatus().isNoContent();

		ocultar(curso.docente(), "answers", sola).expectStatus().isNotFound();
		ocultar(curso.docente(), "comments", comment).expectStatus().isNotFound();
		validar(curso.docente(), "answers", sola).expectStatus().isNotFound();
		ocultar(curso.docente(), "answers", UUID.randomUUID()).expectStatus().isNotFound();
		Comunidad.borrar(curso.alumno(), Comunidad.BASE + "/posts/{id}", post).expectStatus().isNoContent();
		ocultar(curso.docente(), "posts", post).expectStatus().isNotFound();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE post_id = ?", Integer.class,
				post)).isZero();
	}

	// --- Cerrar, reabrir, bloquear y desbloquear ---

	/**
	 * Las reglas del viejo ({@code PostStatusStateService.java:140-156}): cerrar una abierta, reabrir una cerrada,
	 * bloquear una abierta o cerrada, desbloquear una bloqueada, que vuelve al estado de antes. Cerrar y bloquear piden
	 * motivo; son solo de publicaciones.
	 */
	@Test
	void cerrar_reabrir_bloquear_y_desbloquear_siguen_las_reglas_del_viejo() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		RestTestClient docente = curso.docente();

		problema(moderar(docente, "posts", post, "REOPEN", null), 409, "conflict");
		problema(moderar(docente, "posts", post, "UNLOCK", null), 409, "conflict");
		problema(moderar(docente, "posts", post, "CLOSE", null), 400, "validation-error");
		problema(moderar(docente, "posts", post, "LOCK", " "), 400, "validation-error");
		assertThat(estado(post)).isEqualTo("OPEN");

		assertThat(body(moderar(docente, "posts", post, "CLOSE", "Ya se respondió").expectStatus().isOk()))
				.containsEntry("postStatus", "CLOSED").containsEntry("hidden", false);
		problema(moderar(docente, "posts", post, "CLOSE", "otra vez"), 409, "conflict");
		problema(Comunidad.responder(curso.alumno(), post, "tarde"), 409, "post-not-open");

		assertThat(body(moderar(docente, "posts", post, "LOCK", "Se pasó de tono").expectStatus().isOk()))
				.containsEntry("postStatus", "LOCKED");
		problema(moderar(docente, "posts", post, "LOCK", "otra vez"), 409, "conflict");
		problema(moderar(docente, "posts", post, "CLOSE", "bloqueada"), 409, "conflict");
		problema(moderar(docente, "posts", post, "REOPEN", null), 409, "conflict");
		problema(comentarPublicacion(curso.alumno(), post, "no"), 409, "post-not-open");

		assertThat(body(moderar(docente, "posts", post, "UNLOCK", null).expectStatus().isOk()))
				.as("vuelve a cerrada, que es como estaba antes").containsEntry("postStatus", "CLOSED");
		assertThat(body(moderar(docente, "posts", post, "REOPEN", null).expectStatus().isOk()))
				.containsEntry("postStatus", "OPEN");
		moderar(docente, "posts", post, "LOCK", "Desde abierta").expectStatus().isOk();
		assertThat(body(moderar(docente, "posts", post, "UNLOCK", null).expectStatus().isOk()))
				.containsEntry("postStatus", "OPEN");

		problema(moderar(docente, "answers", answer, "CLOSE", "x"), 400, "validation-error");
		problema(moderar(docente, "answers", answer, "LOCK", "x"), 400, "validation-error");
		problema(moderar(docente, "comments", UUID.randomUUID(), "REOPEN", null), 400, "validation-error");
		problema(moderar(docente, "posts", post, "VALIDATE", null), 400, "validation-error");
		assertThat(items(registro(docente, curso.cohorte().id(), "")).stream().map(fila -> fila.get("action")))
				.containsExactly("UNLOCK", "LOCK", "REOPEN", "UNLOCK", "LOCK", "CLOSE");
	}

	// --- Criterio 16: quién modera ---

	/**
	 * Un alumno y el docente de solo lectura reciben 403 y no cambian nada; el administrador y el gestor de la
	 * organización, sin papel en la cohorte, moderan (200); también el gestor y el docente de la cohorte.
	 */
	@Test
	void modera_el_personal_con_papel_y_el_administrador_y_el_gestor_de_la_organizacion() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta lectora = comunidad.docente(curso, "Lectora", "PROFESSOR_READ_ONLY");
		Cuenta gestoraDeLaCohorte = comunidad.docente(curso, "Gestora", "GESTOR");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.alumno(), post);

		ocultar(curso.alumno(), "answers", answer).expectStatus().isForbidden();
		ocultar(lectora.client(), "answers", answer).expectStatus().isForbidden();
		validar(curso.alumno(), "answers", answer).expectStatus().isForbidden();
		validar(lectora.client(), "answers", answer).expectStatus().isForbidden();
		moderar(lectora.client(), "posts", post, "LOCK", "no puede").expectStatus().isForbidden();
		assertThat(jdbc.queryForObject("SELECT hidden FROM community_answer WHERE id = ?", Boolean.class, answer)).isFalse();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE post_id = ?", Integer.class,
				post)).isZero();

		ocultar(curso.escuela().as(Role.ADMIN), "answers", answer).expectStatus().isOk();
		moderar(curso.escuela().as(Role.GESTOR), "answers", answer, "RESTORE", null).expectStatus().isOk();
		ocultar(gestoraDeLaCohorte.client(), "answers", answer).expectStatus().isOk();
		moderar(curso.docente(), "answers", answer, "RESTORE", null).expectStatus().isOk();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE post_id = ?", Integer.class,
				post)).isEqualTo(4);
	}

	/** Moderar sin ser de la comunidad: un docente de otra cohorte es 403; de otra organización, 404. */
	@Test
	void quien_no_es_de_la_comunidad_no_modera() {
		Curso curso = Comunidad.curso(organizations.create());
		Curso ajeno = Comunidad.curso(organizations.create());
		Cuenta docenteAjeno = comunidad.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno");
		UUID post = pregunta(curso.alumno(), foro(curso));

		ocultar(docenteAjeno.client(), "posts", post).expectStatus().isForbidden();
		ocultar(ajeno.docente(), "posts", post).expectStatus().isNotFound();
		assertThat(jdbc.queryForObject("SELECT hidden FROM community_post WHERE id = ?", Boolean.class, post)).isFalse();
	}

	// --- Criterio 19: el sello docente ---

	/**
	 * El docente valida una respuesta: queda validada, se ve en el hilo y se publica {@code ContentValidated}; pedirlo
	 * de nuevo no cambia nada (200, una línea, un evento); quitarlo deja su línea y no publica nada.
	 */
	@Test
	void el_docente_valida_una_respuesta_y_la_publicacion_y_el_sello_se_publica_una_vez() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta autor = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(autor.client(), post);

		assertThat(body(validar(curso.docente(), "answers", answer).expectStatus().isOk()))
				.containsEntry("validated", true).containsEntry("targetType", "ANSWER");
		assertThat(items(respuestas(curso.alumno(), post)).get(0)).containsEntry("validated", true);
		assertThat(oyente.validadasDe(post)).singleElement().satisfies(evento -> {
			assertThat(evento.contentId()).isEqualTo(answer);
			assertThat(evento.authorId()).isEqualTo(autor.id());
			assertThat(evento.validatedBy()).isNotEqualTo(autor.id());
		});

		assertThat(body(validar(curso.docente(), "answers", answer).expectStatus().isOk())).containsEntry("validated", true);
		assertThat(oyente.validadasDe(post)).as("darlo de nuevo no publica otro").hasSize(1);
		assertThat(sellos(post, "VALIDATE")).isEqualTo(1);

		assertThat(body(quitarSello(curso.docente(), "answers", answer).expectStatus().isOk()))
				.containsEntry("validated", false);
		assertThat(body(quitarSello(curso.docente(), "answers", answer).expectStatus().isOk()))
				.containsEntry("validated", false);
		assertThat(sellos(post, "UNVALIDATE")).isEqualTo(1);
		assertThat(oyente.validadasDe(post)).as("quitarlo no publica nada").hasSize(1);

		assertThat(body(validar(curso.docente(), "posts", post).expectStatus().isOk())).containsEntry("validated", true);
		assertThat(body(hilo(curso.alumno(), post).expectStatus().isOk())).containsEntry("validated", true);
		assertThat(items(listado(curso.alumno(), curso.cohorte().id(), "")).get(0)).containsEntry("validated", true);
		assertThat(oyente.validadasDe(post)).hasSize(2);
		validar(curso.docente(), "comments", UUID.randomUUID()).expectStatus().isNotFound();
	}

	// --- El registro ---

	/** El registro lo ven quien modera y el docente de solo lectura, lo último primero y por páginas; un alumno, no. */
	@Test
	@SuppressWarnings("unchecked")
	void el_registro_lo_ve_quien_modera_y_el_docente_de_solo_lectura() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta lectora = comunidad.docente(curso, "Lectora", "PROFESSOR_READ_ONLY");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.alumno(), post);
		ocultar(curso.docente(), "answers", answer).expectStatus().isOk();
		validar(curso.docente(), "posts", post).expectStatus().isOk();
		moderar(curso.docente(), "posts", post, "CLOSE", "Listo").expectStatus().isOk();

		registro(curso.alumno(), curso.cohorte().id(), "").expectStatus().isForbidden();
		for (RestTestClient quien : List.of(curso.docente(), lectora.client(), curso.escuela().as(Role.ADMIN))) {
			assertThat(items(registro(quien, curso.cohorte().id(), "")).stream().map(fila -> fila.get("action")))
					.containsExactly("CLOSE", "VALIDATE", "HIDE");
		}
		Map<String, Object> pagina = body(registro(curso.docente(), curso.cohorte().id(), "size=2").expectStatus().isOk());
		assertThat((List<Object>) pagina.get("items")).hasSize(2);
		assertThat(pagina).containsEntry("totalItems", 3);
		assertThat(items(registro(curso.docente(), curso.cohorte().id(), "page=1&size=2"))).hasSize(1);
		registro(curso.docente(), curso.cohorte().id(), "size=0").expectStatus().isBadRequest();
		registro(curso.docente(), UUID.randomUUID(), "").expectStatus().isNotFound();
	}

	// --- Carreras ---

	/** Cerrar y bloquear a la vez: se ordenan, y el estado final es coherente con las líneas del registro. */
	@Test
	void cerrar_y_bloquear_a_la_vez_se_ordenan_y_el_registro_dice_lo_que_paso() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta otra = comunidad.docente(curso, "Gestora", "GESTOR");
		UUID post = pregunta(curso.alumno(), foro(curso));

		List<RestTestClient> quienes = List.of(curso.docente(), otra.client());
		java.util.concurrent.atomic.AtomicInteger turno = new java.util.concurrent.atomic.AtomicInteger();
		List<Integer> estados = simultaneos(quienes, cliente -> turno.getAndIncrement() == 0
				? moderar(cliente, "posts", post, "CLOSE", "cierro") : moderar(cliente, "posts", post, "LOCK", "bloqueo"));

		assertThat(estados).as("cerrar tiene que ir antes de bloquear, o bloquear y después cerrar es 409")
				.anyMatch(estado -> estado == 200);
		List<String> acciones = jdbc.queryForList(
				"SELECT action FROM community_moderation_action WHERE post_id = ? ORDER BY created_at, id", String.class, post);
		assertThat(acciones).hasSize((int) estados.stream().filter(estado -> estado == 200).count());
		String ultima = acciones.get(acciones.size() - 1);
		assertThat(estado(post)).isEqualTo("LOCK".equals(ultima) ? "LOCKED" : "CLOSED");
	}

	// --- Ayudas ---

	private int registros(UUID target) {
		return jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE target_id = ?", Integer.class,
				target);
	}

	private int sellos(UUID post, String accion) {
		return jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE post_id = ? AND action = ?",
				Integer.class, post, accion);
	}

	private String estado(UUID post) {
		return jdbc.queryForObject("SELECT status FROM community_post WHERE id = ?", String.class, post);
	}

	@SuppressWarnings("unchecked")
	private List<UUID> comentariosDelHilo(RestTestClient quien, UUID post) {
		List<Map<String, Object>> comentarios = (List<Map<String, Object>>) body(hilo(quien, post).expectStatus().isOk())
				.get("comments");
		return ids(comentarios);
	}
}
