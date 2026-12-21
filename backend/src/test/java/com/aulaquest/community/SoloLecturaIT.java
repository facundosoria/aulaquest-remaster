package com.aulaquest.community;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.community.Comunidad.Cuenta;
import com.aulaquest.community.Comunidad.Curso;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.community.Comunidad.BASE;
import static com.aulaquest.community.Comunidad.aceptar;
import static com.aulaquest.community.Comunidad.archivarForo;
import static com.aulaquest.community.Comunidad.body;
import static com.aulaquest.community.Comunidad.comentarPublicacion;
import static com.aulaquest.community.Comunidad.comentarRespuesta;
import static com.aulaquest.community.Comunidad.editar;
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.foros;
import static com.aulaquest.community.Comunidad.hilo;
import static com.aulaquest.community.Comunidad.id;
import static com.aulaquest.community.Comunidad.ids;
import static com.aulaquest.community.Comunidad.items;
import static com.aulaquest.community.Comunidad.listado;
import static com.aulaquest.community.Comunidad.moderar;
import static com.aulaquest.community.Comunidad.ocultar;
import static com.aulaquest.community.Comunidad.pregunta;
import static com.aulaquest.community.Comunidad.problema;
import static com.aulaquest.community.Comunidad.publicar;
import static com.aulaquest.community.Comunidad.quitarSello;
import static com.aulaquest.community.Comunidad.registro;
import static com.aulaquest.community.Comunidad.reportar;
import static com.aulaquest.community.Comunidad.reporte;
import static com.aulaquest.community.Comunidad.reportes;
import static com.aulaquest.community.Comunidad.resolver;
import static com.aulaquest.community.Comunidad.respuesta;
import static com.aulaquest.community.Comunidad.respuestas;
import static com.aulaquest.community.Comunidad.responder;
import static com.aulaquest.community.Comunidad.validar;
import static com.aulaquest.community.Comunidad.votarPublicacion;
import static com.aulaquest.community.Comunidad.votarRespuesta;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterio 20: con la cohorte archivada la comunidad es de solo lectura. Escribir (publicar, responder, comentar,
 * votar, reportar, editar, borrar, aceptar) y moderar (ocultar, cerrar, validar, resolver reportes) es 409
 * {@code community-read-only}, y leer, incluso el registro y los reportes, sigue andando. Un foro archivado, en cambio,
 * frena lo que se escribe en él pero no la moderación ni los reportes ({@code AnswerGuards.java:172-176} del viejo).
 */
@IntegrationTest
class SoloLecturaIT {

	private final TestOrganizations organizations;
	private final Comunidad comunidad;
	private final JdbcTemplate jdbc;

	@Autowired
	SoloLecturaIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.comunidad = new Comunidad(accounts, http);
		this.jdbc = jdbc;
	}

	/** Un alumno publica, responde, comenta, vota y reporta: todo 409, y no queda nada nuevo; leer sigue andando. */
	@Test
	void con_la_cohorte_archivada_el_alumno_no_escribe_y_lee() {
		Armado a = armar();
		Cuenta b = a.otro();
		RestTestClient alumno = a.curso().alumno();
		int antes = filasDeComunidad(a.curso().cohorte().id());

		problema(publicar(alumno, a.foro(), "Una pregunta con la cohorte archivada", "cuerpo", List.of()), 409, "community-read-only");
		problema(responder(alumno, a.post(), "tarde"), 409, "community-read-only");
		problema(comentarPublicacion(alumno, a.post(), "tarde"), 409, "community-read-only");
		problema(comentarRespuesta(alumno, a.answer(), "tarde"), 409, "community-read-only");
		problema(votarPublicacion(alumno, a.post(), 1), 409, "community-read-only");
		problema(votarRespuesta(alumno, a.answer(), 1), 409, "community-read-only");
		problema(reportar(alumno, "posts", a.post(), "SPAM", null), 409, "community-read-only");
		problema(reportar(alumno, "answers", a.answer(), "SPAM", null), 409, "community-read-only");
		problema(reportar(alumno, "comments", a.comment(), "SPAM", null), 409, "community-read-only");
		problema(aceptar(b.client(), a.answer()), 409, "community-read-only");
		problema(editar(b.client(), BASE + "/posts/{id}", Map.of("title", "Un título nuevo para la pregunta"), a.post()), 409,
				"community-read-only");
		problema(Comunidad.borrar(b.client(), BASE + "/posts/{id}", a.post()), 409, "community-read-only");
		problema(editar(a.curso().docente(), BASE + "/answers/{id}", Map.of("body", "x"), a.answer()), 409, "community-read-only");
		problema(publicar(a.curso().docente(), a.foro(), "El docente tampoco publica", "cuerpo", List.of()), 409,
				"community-read-only");
		assertThat(filasDeComunidad(a.curso().cohorte().id())).as("no quedó nada nuevo").isEqualTo(antes);

		assertThat(body(Comunidad.comunidad(alumno, a.curso().cohorte().id()).expectStatus().isOk()))
				.containsEntry("readOnly", true);
		assertThat(Comunidad.list(foros(alumno, a.curso().cohorte().id()).expectStatus().isOk())).hasSize(1);
		assertThat(ids(items(listado(alumno, a.curso().cohorte().id(), "")))).containsExactly(a.post());
		assertThat(body(hilo(alumno, a.post()).expectStatus().isOk())).containsEntry("id", a.post().toString());
		assertThat(ids(items(respuestas(alumno, a.post())))).containsExactly(a.answer());
		Comunidad.get(alumno, BASE + "/cohorts/{id}/tags", a.curso().cohorte().id()).expectStatus().isOk();
	}

	/** Nada se modera con la cohorte archivada, pero el registro y los reportes se leen. */
	@Test
	void con_la_cohorte_archivada_nada_se_modera_y_el_registro_y_los_reportes_se_leen() {
		Armado a = armar();
		RestTestClient docente = a.curso().docente();
		int acciones = jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE cohort_id = ?",
				Integer.class, a.curso().cohorte().id());

		problema(ocultar(docente, "answers", a.answer()), 409, "community-read-only");
		problema(ocultar(docente, "comments", a.comment()), 409, "community-read-only");
		problema(moderar(docente, "posts", a.post(), "CLOSE", "ya no"), 409, "community-read-only");
		problema(moderar(docente, "posts", a.post(), "LOCK", "ya no"), 409, "community-read-only");
		problema(validar(docente, "answers", a.answer()), 409, "community-read-only");
		problema(quitarSello(docente, "answers", a.answer()), 409, "community-read-only");
		problema(resolver(docente, a.reporte(), "RESOLVED", "se hace tarde"), 409, "community-read-only");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE cohort_id = ?", Integer.class,
				a.curso().cohorte().id())).isEqualTo(acciones);
		assertThat(jdbc.queryForObject("SELECT status FROM community_report WHERE id = ?", String.class, a.reporte()))
				.isEqualTo("PENDING");
		assertThat(jdbc.queryForObject("SELECT hidden FROM community_answer WHERE id = ?", Boolean.class, a.answer())).isFalse();

		assertThat(items(registro(docente, a.curso().cohorte().id(), ""))).hasSize(acciones);
		assertThat(ids(items(reportes(docente, a.curso().cohorte().id(), "")))).containsExactly(a.reporte());
		assertThat(ids(items(respuestas(docente, a.post())))).containsExactly(a.answer());
	}

	/**
	 * Un foro archivado no recibe lo que se escribe en él (409), pero quien modera sigue ocultando y resolviendo y los
	 * miembros siguen reportando, como en el viejo.
	 */
	@Test
	void un_foro_archivado_frena_lo_que_se_escribe_pero_no_la_moderacion_ni_los_reportes() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID foro = foro(curso);
		UUID post = pregunta(b.client(), foro);
		UUID answer = respuesta(curso.docente(), post);
		UUID pendiente = reporte(curso.alumno(), "posts", post);
		archivarForo(curso.docente(), foro).expectStatus().isOk();

		problema(responder(curso.alumno(), post, "tarde"), 409, "conflict");
		problema(votarPublicacion(curso.alumno(), post, 1), 409, "conflict");
		problema(publicar(curso.alumno(), foro, "Otra pregunta en el foro archivado", "cuerpo", List.of()), 409, "conflict");

		ocultar(curso.docente(), "answers", answer).expectStatus().isOk();
		validar(curso.docente(), "posts", post).expectStatus().isOk();
		moderar(curso.docente(), "posts", post, "CLOSE", "cerrada").expectStatus().isOk();
		reportar(curso.alumno(), "answers", answer, "SPAM", null).expectStatus().isNotFound();
		reportar(b.client(), "posts", post, "SPAM", null).expectStatus().isCreated();
		resolver(curso.docente(), pendiente, "RESOLVED", "listo").expectStatus().isOk();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_report WHERE status = 'RESOLVED' AND post_id = ?",
				Integer.class, post)).as("resolver uno cierra el otro pendiente").isEqualTo(2);
	}

	// --- Cómo se arma ---

	/** Lo que hay antes de archivar: una pregunta de otro alumno, una respuesta del docente, un comentario y un reporte pendiente. */
	private Armado armar() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta otro = comunidad.alumno(curso, "Beltran");
		UUID foro = foro(curso);
		UUID post = pregunta(otro.client(), foro);
		UUID answer = respuesta(curso.docente(), post);
		UUID comment = id(comentarPublicacion(otro.client(), post, "un comentario").expectStatus().isCreated());
		UUID reporte = reporte(curso.alumno(), "posts", post);
		Comunidad.archivar(curso.docente(), curso.cohorte(), curso.inscripcion(), otroInscripcion(curso, otro));
		return new Armado(curso, otro, foro, post, answer, comment, reporte);
	}

	private UUID otroInscripcion(Curso curso, Cuenta alumno) {
		return jdbc.queryForObject("SELECT id FROM courses_enrollment WHERE cohort_id = ? AND account_id = ?", UUID.class,
				curso.cohorte().id(), alumno.id());
	}

	/** Lo que hay en la cohorte: publicaciones, respuestas, comentarios y reportes, más los puntajes y los contadores. */
	private int filasDeComunidad(UUID cohortId) {
		return jdbc.queryForObject("""
				SELECT (SELECT count(*) FROM community_post WHERE cohort_id = ?)
				     + (SELECT count(*) FROM community_answer WHERE cohort_id = ?)
				     + (SELECT count(*) FROM community_comment WHERE cohort_id = ?)
				     + (SELECT count(*) FROM community_report WHERE cohort_id = ?)
				     + (SELECT COALESCE(sum(score), 0) FROM community_post WHERE cohort_id = ?)
				     + (SELECT COALESCE(sum(score), 0) FROM community_answer WHERE cohort_id = ?)""", Integer.class,
				cohortId, cohortId, cohortId, cohortId, cohortId, cohortId);
	}

	private record Armado(Curso curso, Cuenta otro, UUID foro, UUID post, UUID answer, UUID comment, UUID reporte) {
	}
}
