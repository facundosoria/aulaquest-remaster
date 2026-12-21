package com.aulaquest.community;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import static com.aulaquest.community.Comunidad.comunidad;
import static com.aulaquest.community.Comunidad.crearForo;
import static com.aulaquest.community.Comunidad.editarForo;
import static com.aulaquest.community.Comunidad.foro;
import static com.aulaquest.community.Comunidad.foros;
import static com.aulaquest.community.Comunidad.ids;
import static com.aulaquest.community.Comunidad.list;
import static com.aulaquest.community.Comunidad.mapa;
import static com.aulaquest.community.Comunidad.ordenarForos;
import static com.aulaquest.community.Comunidad.problema;
import static com.aulaquest.community.Comunidad.texto;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterios 1 a 3: la comunidad de una cohorte, quién entra y los foros. Con la cohorte archivada, el criterio 20 de los foros. */
@IntegrationTest
class ComunidadIT {

	private final TestOrganizations organizations;
	private final Comunidad comunidad;
	private final JdbcTemplate jdbc;

	@Autowired
	ComunidadIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.comunidad = new Comunidad(accounts, http);
		this.jdbc = jdbc;
	}

	/** Criterio 1: el alumno validado ve su comunidad como miembro y sin solo lectura. */
	@Test
	void el_alumno_validado_ve_su_comunidad_como_miembro() {
		Curso curso = Comunidad.curso(organizations.create());

		Map<String, Object> respuesta = body(comunidad(curso.alumno(), curso.cohorte().id()).expectStatus().isOk());

		assertThat(respuesta).containsEntry("cohortId", curso.cohorte().id().toString()).containsEntry("readOnly", false)
				.containsEntry("myRole", "MEMBER");
		assertThat(respuesta.get("name")).isNotNull();
		assertThat(respuesta.get("can")).isEqualTo(mapa("post", true, "moderate", false, "manageForums", false,
				"viewModeration", false));
	}

	/** Criterio 1: un alumno pendiente o retirado recibe 403. */
	@Test
	void un_alumno_pendiente_o_retirado_recibe_403() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta pendiente = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Pendiente");
		Comunidad.pendiente(pendiente.client(), curso.cohorte());
		Cuenta retirado = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Retirado");
		UUID inscripcion = Comunidad.validado(curso.docente(), retirado.client(), curso.cohorte(), "L-" + UUID.randomUUID().toString().substring(0, 6));
		comunidad(retirado.client(), curso.cohorte().id()).expectStatus().isOk();
		Comunidad.retirar(curso.docente(), inscripcion);

		problema(comunidad(pendiente.client(), curso.cohorte().id()), 403, "forbidden");
		problema(comunidad(retirado.client(), curso.cohorte().id()), 403, "forbidden");
		problema(foros(pendiente.client(), curso.cohorte().id()), 403, "forbidden");
		problema(foros(retirado.client(), curso.cohorte().id()), 403, "forbidden");
	}

	/** Un docente de la organización sin lugar en la cohorte, o un alumno que no la cursa, recibe 403. */
	@Test
	void una_cuenta_de_la_organizacion_sin_lugar_en_la_cohorte_recibe_403() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta otroDocente = comunidad.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno");
		Cuenta otroAlumno = comunidad.cuenta(curso.escuela(), Role.STUDENT, "Ajeno");

		problema(comunidad(otroDocente.client(), curso.cohorte().id()), 403, "forbidden");
		problema(comunidad(otroAlumno.client(), curso.cohorte().id()), 403, "forbidden");
		problema(crearForo(otroDocente.client(), curso.cohorte().id(), "Un foro"), 403, "forbidden");
	}

	/** Criterio 2: una cohorte en borrador o dada de baja no tiene comunidad, para nadie. */
	@Test
	void una_cohorte_en_borrador_o_dada_de_baja_no_tiene_comunidad() {
		Curso curso = Comunidad.curso(organizations.create());
		Comunidad.Cohorte borrador = Comunidad.cohorteEnBorrador(curso.docente());
		Comunidad.Cohorte baja = Comunidad.cohorteEnBorrador(curso.docente());
		Comunidad.darDeBaja(curso.docente(), baja);

		for (RestTestClient quien : List.of(curso.docente(), curso.alumno(), curso.escuela().as(Role.ADMIN),
				curso.escuela().as(Role.GESTOR))) {
			problema(comunidad(quien, borrador.id()), 404, "not-found");
			problema(comunidad(quien, baja.id()), 404, "not-found");
			problema(foros(quien, borrador.id()), 404, "not-found");
			problema(foros(quien, baja.id()), 404, "not-found");
		}
		problema(crearForo(curso.docente(), borrador.id(), "Un foro"), 404, "not-found");
		problema(comunidad(curso.docente(), UUID.randomUUID()), 404, "not-found");
	}

	/** Criterio 3: el docente con papel crea el foro; el alumno recibe 403. */
	@Test
	void el_docente_crea_un_foro_y_el_alumno_no() {
		Curso curso = Comunidad.curso(organizations.create());

		Map<String, Object> creado = body(Comunidad.post(curso.docente(), Comunidad.BASE + "/cohorts/{c}/forums",
				Map.of("title", "Dudas de la cursada", "description", "Preguntas del práctico"), curso.cohorte().id())
				.expectStatus().isCreated());

		assertThat(creado).containsEntry("title", "Dudas de la cursada").containsEntry("description", "Preguntas del práctico")
				.containsEntry("archived", false).containsEntry("displayOrder", 0).containsEntry("cohortId", curso.cohorte().id().toString());
		problema(crearForo(curso.alumno(), curso.cohorte().id(), "Otro foro"), 403, "forbidden");
		assertThat(list(foros(curso.alumno(), curso.cohorte().id()).expectStatus().isOk())).hasSize(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_forum WHERE cohort_id = ?", Integer.class,
				curso.cohorte().id())).isEqualTo(1);
	}

	/** Criterio 3: el foro 51 de la cohorte es 409 {@code community-limit}; con 50 creados, ninguno más. */
	@Test
	void el_foro_51_de_la_cohorte_es_409() {
		Curso curso = Comunidad.curso(organizations.create());
		for (int i = 0; i < 50; i++) {
			crearForo(curso.docente(), curso.cohorte().id(), "Foro " + i).expectStatus().isCreated();
		}

		crearForo(curso.docente(), curso.cohorte().id(), "Foro 50").expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(Comunidad.PROBLEM + "community-limit").jsonPath("$.limit").isEqualTo(50);

		assertThat(list(foros(curso.docente(), curso.cohorte().id()).expectStatus().isOk())).hasSize(50);
	}

	/**
	 * La carrera del tope: hay 49 foros y otro alta (sin confirmar) ocupa el lugar 49. El alta que llega queda
	 * esperando ese lugar y, cuando el otro confirma, ya no hay lugar: 409, no un foro 51.
	 */
	@Test
	void dos_altas_que_llegan_a_la_vez_con_un_solo_lugar_dejan_pasar_una() throws Exception {
		Curso curso = Comunidad.curso(organizations.create());
		for (int i = 0; i < 49; i++) {
			crearForo(curso.docente(), curso.cohorte().id(), "Foro " + i).expectStatus().isCreated();
		}
		ExecutorService otro = Executors.newSingleThreadExecutor();
		try (Connection conexion = jdbc.getDataSource().getConnection()) {
			conexion.setAutoCommit(false);
			try (PreparedStatement alta = conexion.prepareStatement("""
					INSERT INTO community_forum (id, organization_id, cohort_id, slot, title, display_order, archived,
					    created_by, created_at, updated_at) VALUES (?, ?, ?, 49, 'El foro 50', 49, false, ?, ?, ?)""")) {
				alta.setObject(1, UUID.randomUUID());
				alta.setObject(2, curso.escuela().id());
				alta.setObject(3, curso.cohorte().id());
				alta.setObject(4, UUID.randomUUID());
				alta.setTimestamp(5, Timestamp.from(Instant.now()));
				alta.setTimestamp(6, Timestamp.from(Instant.now()));
				alta.executeUpdate();
			}
			Future<Integer> pedido = otro.submit(() -> crearForo(curso.docente(), curso.cohorte().id(), "El foro que sobra")
					.returnResult(String.class).getStatus().value());
			esperarBloqueo();
			conexion.commit();

			assertThat(pedido.get(30, TimeUnit.SECONDS)).isEqualTo(409);
		} finally {
			otro.shutdownNow();
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM community_forum WHERE cohort_id = ?", Integer.class,
				curso.cohorte().id())).isEqualTo(50);
	}

	private void esperarBloqueo() throws InterruptedException {
		long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (System.nanoTime() < limite) {
			Integer esperando = jdbc.queryForObject(
					"SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND query LIKE '%community_forum%'",
					Integer.class);
			if (esperando != null && esperando > 0) {
				return;
			}
			Thread.sleep(50);
		}
		throw new AssertionError("el alta no quedó esperando el lugar");
	}

	/** Archivar un foro no libera su lugar: el tope cuenta los archivados. */
	@Test
	void un_foro_archivado_sigue_contando_para_el_tope() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID primero = null;
		for (int i = 0; i < 50; i++) {
			UUID creado = Comunidad.id(crearForo(curso.docente(), curso.cohorte().id(), "Foro " + i).expectStatus().isCreated());
			primero = primero == null ? creado : primero;
		}

		Comunidad.archivarForo(curso.docente(), primero).expectStatus().isOk();

		problema(crearForo(curso.docente(), curso.cohorte().id(), "Foro nuevo"), 409, "community-limit");
	}

	/** Criterio 3: un título de 150 pasa y de 151 es 400, contando caracteres. */
	@Test
	void el_titulo_del_foro_llega_a_150_caracteres() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();

		crearForo(curso.docente(), cohorte, texto(150)).expectStatus().isCreated();
		problema(crearForo(curso.docente(), cohorte, texto(151)), 400, "validation-error");
		crearForo(curso.docente(), cohorte, "😀".repeat(150)).expectStatus().isCreated();
		problema(crearForo(curso.docente(), cohorte, "😀".repeat(151)), 400, "validation-error");
		crearForo(curso.docente(), cohorte, "한".repeat(150)).expectStatus().isCreated();
		problema(crearForo(curso.docente(), cohorte, "   "), 400, "validation-error");
		problema(Comunidad.post(curso.docente(), Comunidad.BASE + "/cohorts/{c}/forums", Map.of(), cohorte), 400, "validation-error");
		problema(crearForo(curso.docente(), cohorte, "con nul \0 adentro"), 400, "validation-error");
	}

	@Test
	void la_descripcion_del_foro_llega_a_400_caracteres() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();

		Comunidad.post(curso.docente(), Comunidad.BASE + "/cohorts/{c}/forums", Map.of("title", "Uno", "description", texto(400)),
				cohorte).expectStatus().isCreated();
		problema(Comunidad.post(curso.docente(), Comunidad.BASE + "/cohorts/{c}/forums",
				Map.of("title", "Dos", "description", texto(401)), cohorte), 400, "validation-error");
		Map<String, Object> sinDescripcion = body(Comunidad.post(curso.docente(), Comunidad.BASE + "/cohorts/{c}/forums",
				Map.of("title", "Tres", "description", "   "), cohorte).expectStatus().isCreated());
		assertThat(sinDescripcion.get("description")).isNull();
	}

	/** El docente con papel de solo lectura ve la comunidad y su registro, pero no arma foros. */
	@Test
	void el_docente_de_solo_lectura_participa_pero_no_arma_foros() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta soloLectura = comunidad.docente(curso, "Lectura", "PROFESSOR_READ_ONLY");

		Map<String, Object> respuesta = body(comunidad(soloLectura.client(), curso.cohorte().id()).expectStatus().isOk());

		assertThat(respuesta).containsEntry("myRole", "READ_ONLY_STAFF");
		assertThat(respuesta.get("can")).isEqualTo(mapa("post", true, "moderate", false, "manageForums", false,
				"viewModeration", true));
		problema(crearForo(soloLectura.client(), curso.cohorte().id(), "Un foro"), 403, "forbidden");
		foros(soloLectura.client(), curso.cohorte().id()).expectStatus().isOk();
	}

	/** El administrador y el gestor de la organización, sin papel en la cohorte, entran como moderadores y arman foros. */
	@Test
	void el_administrador_y_el_gestor_de_la_organizacion_entran_a_cualquier_cohorte() {
		Curso curso = Comunidad.curso(organizations.create());

		for (Role rol : List.of(Role.ADMIN, Role.GESTOR)) {
			RestTestClient quien = curso.escuela().as(rol);
			Map<String, Object> respuesta = body(comunidad(quien, curso.cohorte().id()).expectStatus().isOk());
			assertThat(respuesta).containsEntry("myRole", "MODERATOR");
			assertThat(respuesta.get("can")).isEqualTo(mapa("post", true, "moderate", true, "manageForums", true,
					"viewModeration", true));
			crearForo(quien, curso.cohorte().id(), "Foro de " + rol).expectStatus().isCreated();
		}
	}

	@Test
	void el_gestor_de_la_cohorte_modera_y_arma_foros() {
		Curso curso = Comunidad.curso(organizations.create());
		Cuenta gestor = comunidad.docente(curso, "Gestora", "GESTOR");

		assertThat(body(comunidad(gestor.client(), curso.cohorte().id()).expectStatus().isOk())).containsEntry("myRole", "MODERATOR");
		crearForo(gestor.client(), curso.cohorte().id(), "Foro del gestor").expectStatus().isCreated();
	}

	@Test
	void el_foro_se_edita_y_la_descripcion_vacia_la_saca() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = Comunidad.id(Comunidad.post(curso.docente(), Comunidad.BASE + "/cohorts/{c}/forums",
				Map.of("title", "Original", "description", "con descripción"), curso.cohorte().id()).expectStatus().isCreated());

		Map<String, Object> soloTitulo = body(editarForo(curso.docente(), foro, Map.of("title", "Nuevo título")).expectStatus().isOk());
		assertThat(soloTitulo).containsEntry("title", "Nuevo título").containsEntry("description", "con descripción");
		Map<String, Object> sinDescripcion = body(editarForo(curso.docente(), foro, Map.of("description", "")).expectStatus().isOk());
		assertThat(sinDescripcion).containsEntry("title", "Nuevo título");
		assertThat(sinDescripcion.get("description")).isNull();
		problema(editarForo(curso.docente(), foro, Map.of("title", texto(151))), 400, "validation-error");
		problema(editarForo(curso.alumno(), foro, Map.of("title", "Intruso")), 403, "forbidden");
		problema(editarForo(curso.docente(), UUID.randomUUID(), Map.of("title", "Nada")), 404, "not-found");
	}

	/** El orden nombra todos los foros de la cohorte, una vez cada uno; los demás pedidos son 400. */
	@Test
	void el_orden_nombra_todos_los_foros_una_sola_vez() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID a = foro(curso);
		UUID b = foro(curso);
		UUID c = foro(curso);
		Comunidad.archivarForo(curso.docente(), b).expectStatus().isOk();

		List<Map<String, Object>> orden = list(ordenarForos(curso.docente(), cohorte, List.of(c, a, b)).expectStatus().isOk());

		assertThat(ids(orden)).containsExactly(c, a, b);
		assertThat(ids(list(foros(curso.alumno(), cohorte).expectStatus().isOk()))).containsExactly(c, a, b);
		problema(ordenarForos(curso.docente(), cohorte, List.of(c, a)), 400, "validation-error");
		problema(ordenarForos(curso.docente(), cohorte, List.of(c, a, a)), 400, "validation-error");
		problema(ordenarForos(curso.docente(), cohorte, List.of(c, a, b, UUID.randomUUID())), 400, "validation-error");
		problema(ordenarForos(curso.docente(), cohorte, Collections.nCopies(51, UUID.randomUUID())), 400, "validation-error");
		problema(Comunidad.put(curso.docente(), Comunidad.BASE + "/cohorts/{c}/forums/order", Map.of(), cohorte), 400, "validation-error");
		problema(ordenarForos(curso.alumno(), cohorte, List.of(c, a, b)), 403, "forbidden");
		assertThat(ids(list(foros(curso.alumno(), cohorte).expectStatus().isOk()))).containsExactly(c, a, b);
	}

	@Test
	void un_foro_de_otra_cohorte_no_entra_en_el_orden() {
		Curso curso = Comunidad.curso(organizations.create());
		Comunidad.Cohorte otra = Comunidad.cohorteActiva(curso.docente());
		UUID mio = foro(curso);
		UUID ajeno = Comunidad.id(crearForo(curso.docente(), otra.id(), "Foro de la otra").expectStatus().isCreated());

		problema(ordenarForos(curso.docente(), curso.cohorte().id(), List.of(mio, ajeno)), 400, "validation-error");
		assertThat(ids(list(foros(curso.docente(), curso.cohorte().id()).expectStatus().isOk()))).containsExactly(mio);
	}

	@Test
	void archivar_un_foro_lo_deja_a_la_vista_y_repetirlo_no_cambia_nada() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);

		Map<String, Object> primero = body(Comunidad.archivarForo(curso.docente(), foro).expectStatus().isOk());
		Map<String, Object> segundo = body(Comunidad.archivarForo(curso.docente(), foro).expectStatus().isOk());

		assertThat(primero).containsEntry("archived", true);
		assertThat(segundo).containsEntry("archived", true).containsEntry("updatedAt", primero.get("updatedAt"));
		assertThat(list(foros(curso.alumno(), curso.cohorte().id()).expectStatus().isOk())).singleElement()
				.satisfies(f -> assertThat(f).containsEntry("archived", true));
		problema(Comunidad.archivarForo(curso.alumno(), foro), 403, "forbidden");
	}

	/**
	 * Criterio 20, la parte de los foros: con la cohorte archivada por la API de {@code courses} (sin ningún evento
	 * hacia {@code community}), armar foros es 409 {@code community-read-only}, el alumno ve la comunidad de solo
	 * lectura y los foros se siguen viendo.
	 */
	@Test
	void con_la_cohorte_archivada_los_foros_no_se_cambian_y_se_siguen_viendo() {
		Curso curso = Comunidad.curso(organizations.create());
		UUID foro = foro(curso);
		Comunidad.archivar(curso.docente(), curso.cohorte(), curso.inscripcion());

		problema(crearForo(curso.docente(), curso.cohorte().id(), "Foro nuevo"), 409, "community-read-only");
		problema(editarForo(curso.docente(), foro, Map.of("title", "Otro")), 409, "community-read-only");
		problema(Comunidad.archivarForo(curso.docente(), foro), 409, "community-read-only");
		problema(ordenarForos(curso.docente(), curso.cohorte().id(), List.of(foro)), 409, "community-read-only");
		Map<String, Object> respuesta = body(comunidad(curso.alumno(), curso.cohorte().id()).expectStatus().isOk());
		assertThat(respuesta).containsEntry("readOnly", true).containsEntry("myRole", "MEMBER");
		assertThat(respuesta.get("can")).isEqualTo(mapa("post", false, "moderate", false, "manageForums", false,
				"viewModeration", false));
		assertThat(body(comunidad(curso.docente(), curso.cohorte().id()).expectStatus().isOk()).get("can"))
				.isEqualTo(mapa("post", false, "moderate", false, "manageForums", false, "viewModeration", true));
		assertThat(list(foros(curso.alumno(), curso.cohorte().id()).expectStatus().isOk())).hasSize(1);
	}

	/** Un foro nuevo choca contra otro que se creó a la vez: ninguno de los dos se pierde ni se repite el lugar. */
	@Test
	void los_foros_creados_uno_tras_otro_tienen_lugares_distintos() {
		Curso curso = Comunidad.curso(organizations.create());
		List<UUID> creados = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			creados.add(foro(curso));
		}

		assertThat(jdbc.queryForList("SELECT slot FROM community_forum WHERE cohort_id = ? ORDER BY slot", Integer.class,
				curso.cohorte().id())).containsExactly(0, 1, 2, 3, 4);
		assertThat(ids(list(foros(curso.alumno(), curso.cohorte().id()).expectStatus().isOk()))).containsExactlyElementsOf(creados);
	}
}
