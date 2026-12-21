package com.aulaquest.community;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.community.Comunidad.Curso;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.community.Comunidad.archivarForo;
import static com.aulaquest.community.Comunidad.comentarPublicacion;
import static com.aulaquest.community.Comunidad.pregunta;
import static com.aulaquest.community.Comunidad.respuesta;
import static com.aulaquest.community.Comunidad.comunidad;
import static com.aulaquest.community.Comunidad.crearForo;
import static com.aulaquest.community.Comunidad.editarForo;
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.foros;
import static com.aulaquest.community.Comunidad.ordenarForos;
import static com.aulaquest.community.Comunidad.problema;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 21: lo de otra organización no existe, ni para su administrador. */
@IntegrationTest
class AislamientoComunidadIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	AislamientoComunidadIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void la_comunidad_y_los_foros_de_otra_organizacion_no_se_ven_ni_se_cambian() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID foro = foro(curso);
		TestOrganization otra = organizations.create();
		Curso cursoOtra = Comunidad.curso(otra);

		for (RestTestClient cliente : List.of(otra.as(Role.ADMIN), otra.as(Role.GESTOR), cursoOtra.docente(),
				cursoOtra.alumno())) {
			problema(comunidad(cliente, cohorte), 404, "not-found");
			problema(foros(cliente, cohorte), 404, "not-found");
		}
		for (RestTestClient cliente : List.of(otra.as(Role.ADMIN), otra.as(Role.GESTOR), cursoOtra.docente())) {
			problema(crearForo(cliente, cohorte, "Intruso"), 404, "not-found");
			problema(ordenarForos(cliente, cohorte, List.of(foro)), 404, "not-found");
		}
		// El alumno ni siquiera tiene el permiso de armar foros: lo frena antes de buscar la cohorte.
		problema(crearForo(cursoOtra.alumno(), cohorte, "Intruso"), 403, "forbidden");
		for (RestTestClient cliente : List.of(otra.as(Role.ADMIN), otra.as(Role.GESTOR), cursoOtra.docente())) {
			// Con una cohorte propia y el id del foro ajeno, tampoco: el foro no existe.
			problema(editarForo(cliente, foro, Map.of("title", "Intruso")), 404, "not-found");
			problema(archivarForo(cliente, foro), 404, "not-found");
			problema(ordenarForos(cliente, cursoOtra.cohorte().id(), List.of(foro)), 400, "validation-error");
		}
		assertThat(jdbc.queryForObject("SELECT title FROM community_forum WHERE id = ?", String.class, foro)).isNotEqualTo("Intruso");
		assertThat(jdbc.queryForObject("SELECT archived FROM community_forum WHERE id = ?", Boolean.class, foro)).isFalse();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_forum WHERE cohort_id = ?", Integer.class, cohorte))
				.isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_forum WHERE cohort_id = ?", Integer.class,
				cursoOtra.cohorte().id())).isZero();
	}

	/** La parte de las publicaciones del criterio 21: el hilo, sus respuestas, comentarios y votos de otra organización no existen. */
	@Test
	void las_publicaciones_de_otra_organizacion_no_se_ven_ni_se_escriben() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID foro = foro(curso);
		UUID post = pregunta(curso.alumno(), foro);
		UUID answer = respuesta(curso.docente(), post);
		UUID comment = Comunidad.id(comentarPublicacion(curso.docente(), post, "uno").expectStatus().isCreated());
		TestOrganization otra = organizations.create();
		Curso cursoOtra = Comunidad.curso(otra);

		for (RestTestClient cliente : List.of(otra.as(Role.ADMIN), otra.as(Role.GESTOR), cursoOtra.docente(), cursoOtra.alumno())) {
			problema(Comunidad.listado(cliente, cohorte, ""), 404, "not-found");
			problema(Comunidad.get(cliente, Comunidad.BASE + "/cohorts/{c}/tags", cohorte), 404, "not-found");
			problema(Comunidad.hilo(cliente, post), 404, "not-found");
			problema(Comunidad.respuestas(cliente, post), 404, "not-found");
			problema(Comunidad.publicar(cliente, foro, "Una pregunta que no entra", Comunidad.CUERPO, List.of()), 404, "not-found");
			problema(Comunidad.responder(cliente, post, "no entra"), 404, "not-found");
			problema(comentarPublicacion(cliente, post, "no entra"), 404, "not-found");
			problema(Comunidad.comentarRespuesta(cliente, answer, "no entra"), 404, "not-found");
			problema(Comunidad.votarPublicacion(cliente, post, 1), 404, "not-found");
			problema(Comunidad.votarRespuesta(cliente, answer, 1), 404, "not-found");
			problema(Comunidad.aceptar(cliente, answer), 404, "not-found");
			problema(Comunidad.editar(cliente, Comunidad.BASE + "/posts/{id}", Map.of("body", "x"), post), 404, "not-found");
			problema(Comunidad.editar(cliente, Comunidad.BASE + "/answers/{id}", Map.of("body", "x"), answer), 404, "not-found");
			problema(Comunidad.editar(cliente, Comunidad.BASE + "/comments/{id}", Map.of("body", "x"), comment), 404, "not-found");
			problema(Comunidad.borrar(cliente, Comunidad.BASE + "/posts/{id}", post), 404, "not-found");
			problema(Comunidad.borrar(cliente, Comunidad.BASE + "/answers/{id}", answer), 404, "not-found");
			problema(Comunidad.borrar(cliente, Comunidad.BASE + "/comments/{id}", comment), 404, "not-found");
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_post WHERE cohort_id = ?", Integer.class, cohorte)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_answer WHERE post_id = ?", Integer.class, post)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_comment WHERE post_id = ? AND NOT deleted", Integer.class, post)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_vote WHERE target_id IN (?, ?)", Integer.class, post, answer)).isZero();
		assertThat(jdbc.queryForObject("SELECT NOT deleted AND score = 0 AND body = ? FROM community_post WHERE id = ?", Boolean.class,
				Comunidad.CUERPO, post)).isTrue();
	}

	/**
	 * La parte de la moderación y los reportes del criterio 21: ocultar, cerrar, validar, reportar, listar, resolver y el
	 * registro de otra organización no existen (404), ni para su administrador; lo ajeno queda como estaba.
	 */
	@Test
	void la_moderacion_el_sello_y_los_reportes_de_otra_organizacion_no_se_ven_ni_se_resuelven() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID answer = respuesta(curso.docente(), post);
		UUID comment = Comunidad.id(comentarPublicacion(curso.docente(), post, "uno").expectStatus().isCreated());
		UUID reporte = Comunidad.reporte(curso.alumno(), "answers", answer);
		TestOrganization otra = organizations.create();
		Curso cursoOtra = Comunidad.curso(otra);

		for (RestTestClient cliente : List.of(otra.as(Role.ADMIN), otra.as(Role.GESTOR), cursoOtra.docente())) {
			problema(Comunidad.ocultar(cliente, "posts", post), 404, "not-found");
			problema(Comunidad.ocultar(cliente, "answers", answer), 404, "not-found");
			problema(Comunidad.ocultar(cliente, "comments", comment), 404, "not-found");
			problema(Comunidad.moderar(cliente, "posts", post, "LOCK", "no es suya"), 404, "not-found");
			problema(Comunidad.validar(cliente, "posts", post), 404, "not-found");
			problema(Comunidad.quitarSello(cliente, "answers", answer), 404, "not-found");
			problema(Comunidad.reportes(cliente, cohorte, ""), 404, "not-found");
			problema(Comunidad.resolver(cliente, reporte, "RESOLVED", "no es suyo"), 404, "not-found");
			problema(Comunidad.registro(cliente, cohorte, ""), 404, "not-found");
		}
		for (RestTestClient cliente : List.of(otra.as(Role.ADMIN), otra.as(Role.GESTOR), cursoOtra.docente(), cursoOtra.alumno())) {
			problema(Comunidad.reportar(cliente, "posts", post, "SPAM", null), 404, "not-found");
			problema(Comunidad.reportar(cliente, "answers", answer, "SPAM", null), 404, "not-found");
			problema(Comunidad.reportar(cliente, "comments", comment, "SPAM", null), 404, "not-found");
		}
		// El alumno de otra organización no tiene los permisos de moderar: lo frena la puerta, antes de buscar nada.
		problema(Comunidad.ocultar(cursoOtra.alumno(), "answers", answer), 403, "forbidden");
		problema(Comunidad.reportes(cursoOtra.alumno(), cohorte, ""), 403, "forbidden");
		problema(Comunidad.resolver(cursoOtra.alumno(), reporte, "RESOLVED", "no"), 403, "forbidden");

		assertThat(jdbc.queryForObject("SELECT NOT hidden AND status = 'OPEN' AND NOT validated FROM community_post WHERE id = ?",
				Boolean.class, post)).isTrue();
		assertThat(jdbc.queryForObject("SELECT NOT hidden AND NOT validated FROM community_answer WHERE id = ?", Boolean.class,
				answer)).isTrue();
		assertThat(jdbc.queryForObject("SELECT NOT hidden FROM community_comment WHERE id = ?", Boolean.class, comment)).isTrue();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_moderation_action WHERE cohort_id = ?", Integer.class,
				cohorte)).isZero();
		assertThat(jdbc.queryForObject("SELECT status FROM community_report WHERE id = ?", String.class, reporte))
				.isEqualTo("PENDING");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_report WHERE cohort_id = ?", Integer.class, cohorte))
				.isEqualTo(1);
		// Y lo propio sigue andando: los reportes de la organización de origen se ven y se resuelven.
		assertThat(Comunidad.ids(Comunidad.items(Comunidad.reportes(curso.docente(), cohorte, "")))).containsExactly(reporte);
		Comunidad.resolver(curso.docente(), reporte, "RESOLVED", "lo propio anda").expectStatus().isOk();
	}
}
