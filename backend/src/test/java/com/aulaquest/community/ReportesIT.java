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
import com.aulaquest.community.spi.event.ReportOutcome;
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
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.id;
import static com.aulaquest.community.Comunidad.ids;
import static com.aulaquest.community.Comunidad.items;
import static com.aulaquest.community.Comunidad.ocultar;
import static com.aulaquest.community.Comunidad.pregunta;
import static com.aulaquest.community.Comunidad.problema;
import static com.aulaquest.community.Comunidad.reportar;
import static com.aulaquest.community.Comunidad.reporte;
import static com.aulaquest.community.Comunidad.reportes;
import static com.aulaquest.community.Comunidad.resolver;
import static com.aulaquest.community.Comunidad.respuesta;
import static com.aulaquest.community.Comunidad.simultaneos;
import static com.aulaquest.community.Comunidad.texto;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 17 y 18: reportar una publicación, una respuesta o un comentario, el reporte pendiente repetido, la lista
 * de reportes de quien modera y resolver o descartar con notas. Las carreras de las operaciones idempotentes (el
 * mismo reporte dos veces, la misma resolución dos veces) dejan una sola fila y un solo evento.
 */
@IntegrationTest
class ReportesIT {

	private final TestOrganizations organizations;
	private final Comunidad comunidad;
	private final JdbcTemplate jdbc;
	private final PublicacionesIT.Oyente oyente;

	@Autowired
	ReportesIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			PublicacionesIT.Oyente oyente) {
		this.organizations = organizations;
		this.comunidad = new Comunidad(accounts, http);
		this.jdbc = jdbc;
		this.oyente = oyente;
	}

	// --- Criterio 17: reportar ---

	/** {@code OTHER} sin descripción es 400; con descripción, 201 y {@code ReportCreated}; repetirlo con el primero pendiente, 409. */
	@Test
	@SuppressWarnings("unchecked")
	void reportar_un_comentario_con_OTHER_pide_descripcion_y_repetirlo_es_409() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta autor = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(curso.alumno(), foro(curso));
		UUID comment = id(comentarPublicacion(autor.client(), post, "un comentario discutible").expectStatus().isCreated());

		problema(reportar(curso.alumno(), "comments", comment, "OTHER", null), 400, "validation-error");
		problema(reportar(curso.alumno(), "comments", comment, "OTHER", "   "), 400, "validation-error");
		problema(reportar(curso.alumno(), "comments", comment, null, "algo"), 400, "validation-error");
		problema(reportar(curso.alumno(), "comments", comment, "DUPLICATE", "algo"), 400, "validation-error");
		assertThat(filas(comment)).isZero();

		Map<String, Object> creado = body(reportar(curso.alumno(), "comments", comment, "OTHER", "  Insulta a otro alumno  ")
				.expectStatus().isCreated());
		assertThat(creado).containsEntry("status", "PENDING").containsEntry("reason", "OTHER")
				.containsEntry("description", "Insulta a otro alumno").containsEntry("targetType", "COMMENT")
				.containsEntry("targetId", comment.toString()).containsEntry("targetExcerpt", "un comentario discutible")
				.containsEntry("postId", post.toString());
		assertThat((Map<String, Object>) creado.get("reporter")).containsEntry("id", curso.alumnoId().toString());
		assertThat(oyente.reportesDe(post)).singleElement().satisfies(evento -> {
			assertThat(evento.reportId()).hasToString((String) creado.get("id"));
			assertThat(evento.contentId()).isEqualTo(comment);
			assertThat(evento.reporterId()).isEqualTo(curso.alumnoId());
		});

		problema(reportar(curso.alumno(), "comments", comment, "SPAM", null), 409, "conflict");
		assertThat(filas(comment)).as("el segundo no deja nada y el primero sigue").isEqualTo(1);
		assertThat(oyente.reportesDe(post)).hasSize(1);
		assertThat(jdbc.queryForObject("SELECT reason FROM community_report WHERE target_id = ?", String.class, comment))
				.isEqualTo("OTHER");
	}

	/** Se reporta una publicación, una respuesta y un comentario; otro miembro puede reportar lo mismo; resuelto, se puede volver a reportar. */
	@Test
	void cada_miembro_tiene_un_reporte_pendiente_por_cosa_y_resuelto_vuelve_a_poder_reportar() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		Cuenta c = comunidad.alumno(curso, "Cabral");
		UUID post = pregunta(b.client(), foro(curso));
		UUID answer = respuesta(c.client(), post);

		UUID primero = reporte(curso.alumno(), "posts", post);
		reporte(curso.alumno(), "answers", answer);
		reporte(c.client(), "posts", post);
		reporte(curso.docente(), "posts", post);
		problema(reportar(curso.alumno(), "posts", post, "SPAM", null), 409, "conflict");
		problema(reportar(curso.docente(), "posts", post, "OFFENSIVE", null), 409, "conflict");

		resolver(curso.docente(), primero, "RESOLVED", "Visto").expectStatus().isOk();
		reportar(curso.alumno(), "posts", post, "INAPPROPRIATE", "ahora por otra cosa").expectStatus().isCreated();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_report WHERE target_id = ?", Integer.class, post))
				.isEqualTo(4);
	}

	/** Dos reportes iguales a la vez: uno es 201, el otro 409, y queda una sola fila y un solo evento. */
	@Test
	void dos_reportes_iguales_a_la_vez_dejan_uno_solo() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(comunidad.alumno(curso, "Beltran").client(), foro(curso));
		RestTestClient alumno = curso.alumno();

		List<Integer> estados = simultaneos(List.of(alumno, alumno, alumno), cliente -> reportar(cliente, "posts", post, "SPAM", null));

		assertThat(estados).containsExactlyInAnyOrder(201, 409, 409);
		assertThat(filas(post)).isEqualTo(1);
		assertThat(oyente.reportesDe(post)).hasSize(1);
	}

	/** El largo de la descripción: 500 pasa, 501 es 400 y la columna alcanza. */
	@Test
	void la_descripcion_del_reporte_llega_a_500_caracteres() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID post = pregunta(comunidad.alumno(curso, "Beltran").client(), foro(curso));

		problema(reportar(curso.alumno(), "posts", post, "OTHER", texto(501)), 400, "validation-error");
		problema(reportar(curso.alumno(), "posts", post, "OTHER", "a\u0000b"), 400, "validation-error");
		assertThat(filas(post)).isZero();
		reportar(curso.alumno(), "posts", post, "OTHER", texto(499) + "😀").expectStatus().isCreated();
		assertThat(jdbc.queryForObject("SELECT char_length(description) FROM community_report WHERE target_id = ?",
				Integer.class, post)).isEqualTo(500);
	}

	/** No se reporta lo que no se puede abrir (404, sin confirmar que existe) ni se reporta sin ser de la cohorte. */
	@Test
	void no_se_reporta_lo_que_quien_reporta_no_puede_abrir() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID foro = foro(curso);
		UUID oculta = pregunta(b.client(), foro);
		UUID borrada = pregunta(b.client(), foro);
		UUID respuestaOculta = respuesta(b.client(), pregunta(curso.docente(), foro));
		ocultar(curso.docente(), "posts", oculta).expectStatus().isOk();
		ocultar(curso.docente(), "answers", respuestaOculta).expectStatus().isOk();
		Comunidad.borrar(b.client(), Comunidad.BASE + "/posts/{id}", borrada).expectStatus().isNoContent();

		reportar(curso.alumno(), "posts", oculta, "SPAM", null).expectStatus().isNotFound();
		reportar(curso.alumno(), "posts", borrada, "SPAM", null).expectStatus().isNotFound();
		reportar(curso.alumno(), "answers", respuestaOculta, "SPAM", null).expectStatus().isNotFound();
		reportar(curso.alumno(), "comments", UUID.randomUUID(), "SPAM", null).expectStatus().isNotFound();
		reportar(b.client(), "posts", oculta, "SPAM", null).expectStatus().isCreated();

		Cuenta ajeno = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Ajeno");
		reportar(ajeno.client(), "posts", respuestaPublica(curso, foro), "SPAM", null).expectStatus().isForbidden();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_report WHERE cohort_id = ?", Integer.class,
				curso.cohorte().id())).isEqualTo(1);
	}

	// --- Criterio 18: la lista y resolver ---

	/** Un alumno y el docente de solo lectura no ven la lista (403); quien modera, sí: pendientes primero lo último. */
	@Test
	@SuppressWarnings("unchecked")
	void la_lista_de_reportes_es_de_quien_modera() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta lectora = comunidad.docente(curso, "Lectora", "PROFESSOR_READ_ONLY");
		Cuenta b = comunidad.alumno(curso, "Beltran");
		UUID post = pregunta(b.client(), foro(curso));
		UUID comment = id(comentarPublicacion(b.client(), post, "texto del comentario").expectStatus().isCreated());
		UUID uno = reporte(curso.alumno(), "posts", post);
		UUID dos = reporte(curso.alumno(), "comments", comment);

		reportes(curso.alumno(), curso.cohorte().id(), "").expectStatus().isForbidden();
		reportes(lectora.client(), curso.cohorte().id(), "").expectStatus().isForbidden();
		reportes(curso.docente(), UUID.randomUUID(), "").expectStatus().isNotFound();

		List<Map<String, Object>> pendientes = items(reportes(curso.docente(), curso.cohorte().id(), ""));
		assertThat(ids(pendientes)).containsExactly(dos, uno);
		assertThat(pendientes.get(0)).containsEntry("targetExcerpt", "texto del comentario")
				.containsEntry("targetHidden", false).containsEntry("targetDeleted", false);
		assertThat(ids(items(reportes(curso.escuela().as(Role.ADMIN), curso.cohorte().id(), "status=PENDING")))).hasSize(2);
		assertThat(items(reportes(curso.docente(), curso.cohorte().id(), "status=RESOLVED"))).isEmpty();
		assertThat(items(reportes(curso.docente(), curso.cohorte().id(), "size=1"))).hasSize(1);
		reportes(curso.docente(), curso.cohorte().id(), "status=PENDIENTE").expectStatus().isBadRequest();
		reportes(curso.docente(), curso.cohorte().id(), "size=101").expectStatus().isBadRequest();

		resolver(curso.docente(), uno, "DISMISSED", "No es spam").expectStatus().isOk();
		assertThat(ids(items(reportes(curso.docente(), curso.cohorte().id(), "")))).containsExactly(dos);
		List<Map<String, Object>> descartados = items(reportes(curso.docente(), curso.cohorte().id(), "status=DISMISSED"));
		assertThat(descartados).singleElement().satisfies(fila -> {
			assertThat(fila).containsEntry("resolutionNotes", "No es spam").containsKey("resolvedAt");
			assertThat((Map<String, Object>) fila.get("resolvedBy")).isNotNull();
		});
	}

	/** Resolver con notas: {@code RESOLVED} y {@code ReportResolved}; sin notas es 400; un alumno no puede (403). */
	@Test
	void resolver_con_notas_publica_el_evento_y_pide_notas() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta lectora = comunidad.docente(curso, "Lectora", "PROFESSOR_READ_ONLY");
		UUID post = pregunta(comunidad.alumno(curso, "Beltran").client(), foro(curso));
		UUID reporte = reporte(curso.alumno(), "posts", post);

		problema(resolver(curso.docente(), reporte, "RESOLVED", null), 400, "validation-error");
		problema(resolver(curso.docente(), reporte, "RESOLVED", "   "), 400, "validation-error");
		problema(resolver(curso.docente(), reporte, "RESOLVED", texto(501)), 400, "validation-error");
		problema(resolver(curso.docente(), reporte, "PENDING", "no"), 400, "validation-error");
		problema(resolver(curso.docente(), reporte, null, "no"), 400, "validation-error");
		resolver(curso.alumno(), reporte, "RESOLVED", "yo").expectStatus().isForbidden();
		resolver(lectora.client(), reporte, "RESOLVED", "ella").expectStatus().isForbidden();
		resolver(curso.docente(), UUID.randomUUID(), "RESOLVED", "no existe").expectStatus().isNotFound();
		assertThat(estadoDe(reporte)).isEqualTo("PENDING");
		assertThat(oyente.resueltosDe(post)).isEmpty();

		Map<String, Object> resuelto = body(resolver(curso.docente(), reporte, "RESOLVED", "  Ya lo oculté  ").expectStatus()
				.isOk());
		assertThat(resuelto).containsEntry("status", "RESOLVED").containsEntry("resolutionNotes", "Ya lo oculté");
		assertThat(oyente.resueltosDe(post)).singleElement().satisfies(evento -> {
			assertThat(evento.reportId()).isEqualTo(reporte);
			assertThat(evento.reporterId()).isEqualTo(curso.alumnoId());
			assertThat(evento.status()).isEqualTo(ReportOutcome.RESOLVED);
			assertThat(evento.resolvedBy()).isNotEqualTo(curso.alumnoId());
		});

		problema(resolver(curso.docente(), reporte, "DISMISSED", "otra vez"), 409, "conflict");
		assertThat(estadoDe(reporte)).as("el que ya estaba resuelto sigue así").isEqualTo("RESOLVED");
		assertThat(oyente.resueltosDe(post)).hasSize(1);

		UUID largo = reporte(comunidad.alumno(curso, "Cabral").client(), "posts", post);
		resolver(curso.docente(), largo, "DISMISSED", texto(500)).expectStatus().isOk();
		assertThat(jdbc.queryForObject("SELECT char_length(resolution_notes) FROM community_report WHERE id = ?",
				Integer.class, largo)).isEqualTo(500);
	}

	/**
	 * Regla del viejo ({@code ReportModerationService.java:385-400}): resolver uno cierra los demás pendientes sobre lo
	 * mismo con el mismo resultado y las mismas notas, cada uno con su evento; los de otra cosa no se tocan.
	 */
	@Test
	void resolver_uno_cierra_los_demas_pendientes_sobre_lo_mismo() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta b = comunidad.alumno(curso, "Beltran");
		Cuenta c = comunidad.alumno(curso, "Cabral");
		UUID foro = foro(curso);
		UUID post = pregunta(b.client(), foro);
		UUID otra = pregunta(b.client(), foro);
		UUID deAlumno = reporte(curso.alumno(), "posts", post);
		UUID deC = reporte(c.client(), "posts", post);
		UUID deDocente = reporte(curso.docente(), "posts", post);
		UUID deOtra = reporte(curso.alumno(), "posts", otra);

		resolver(curso.docente(), deC, "DISMISSED", "No infringe nada").expectStatus().isOk();

		for (UUID cerrado : List.of(deAlumno, deC, deDocente)) {
			assertThat(estadoDe(cerrado)).isEqualTo("DISMISSED");
			assertThat(jdbc.queryForObject("SELECT resolution_notes FROM community_report WHERE id = ?", String.class, cerrado))
					.isEqualTo("No infringe nada");
		}
		assertThat(estadoDe(deOtra)).isEqualTo("PENDING");
		assertThat(oyente.resueltosDe(post)).hasSize(3).allSatisfy(evento -> assertThat(evento.status())
				.isEqualTo(ReportOutcome.DISMISSED));
		assertThat(oyente.resueltosDe(post).stream().map(evento -> evento.reporterId()).toList())
				.containsExactlyInAnyOrder(curso.alumnoId(), c.id(), jdbc.queryForObject(
						"SELECT reporter_id FROM community_report WHERE id = ?", UUID.class, deDocente));
		assertThat(oyente.resueltosDe(otra)).isEmpty();
	}

	// --- Carreras ---

	/**
	 * Dos moderadores resuelven reportes distintos de lo mismo a la vez, muchas veces: se esperan en el mismo orden y no
	 * se traban entre sí. Cada reporte termina cerrado una sola vez con un solo evento.
	 */
	@Test
	void dos_resoluciones_de_reportes_distintos_de_lo_mismo_no_se_traban() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta otra = comunidad.docente(curso, "Gestora", "GESTOR");
		List<RestTestClient> reportantes = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			reportantes.add(comunidad.alumno(curso, "Reporta" + i).client());
		}
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			for (int ronda = 0; ronda < 8; ronda++) {
				UUID post = pregunta(curso.alumno(), foro(curso));
				List<UUID> abiertos = new ArrayList<>();
				for (RestTestClient reportante : reportantes) {
					abiertos.add(reporte(reportante, "posts", post));
				}
				CountDownLatch salida = new CountDownLatch(1);
				Future<Integer> uno = pool.submit(() -> {
					salida.await();
					return resolver(curso.docente(), abiertos.get(0), "RESOLVED", "uno").returnResult(String.class).getStatus()
							.value();
				});
				Future<Integer> dos = pool.submit(() -> {
					salida.await();
					return resolver(otra.client(), abiertos.get(2), "DISMISSED", "dos").returnResult(String.class).getStatus()
							.value();
				});
				salida.countDown();
				assertThat(List.of(uno.get(30, TimeUnit.SECONDS), dos.get(30, TimeUnit.SECONDS)))
						.as("ronda " + ronda + ": cada resolución es 200 o 409, ninguna se traba ni da 500")
						.allMatch(estado -> estado == 200 || estado == 409).contains(200);
				for (UUID cerrado : abiertos) {
					assertThat(estadoDe(cerrado)).isIn("RESOLVED", "DISMISSED");
				}
				assertThat(oyente.resueltosDe(post)).as("un evento por reporte").hasSize(3);
			}
		} finally {
			pool.shutdownNow();
		}
	}

	// --- Ayudas ---

	private int filas(UUID target) {
		return jdbc.queryForObject("SELECT count(*) FROM community_report WHERE target_id = ?", Integer.class, target);
	}

	private String estadoDe(UUID reporte) {
		return jdbc.queryForObject("SELECT status FROM community_report WHERE id = ?", String.class, reporte);
	}

	/** Una publicación visible de la cohorte. */
	private UUID respuestaPublica(Curso curso, UUID foro) {
		return pregunta(curso.docente(), foro);
	}
}
