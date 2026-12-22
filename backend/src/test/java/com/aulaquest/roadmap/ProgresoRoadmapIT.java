package com.aulaquest.roadmap;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.roadmap.spi.StudentProgress;
import com.aulaquest.roadmap.spi.XpCredit;
import com.aulaquest.roadmap.spi.XpCredits;
import com.aulaquest.roadmap.spi.XpSource;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static com.aulaquest.roadmap.Camino.conXp;
import static com.aulaquest.roadmap.Camino.crearNodo;
import static com.aulaquest.roadmap.Camino.deAlumno;
import static com.aulaquest.roadmap.Camino.mio;
import static com.aulaquest.roadmap.Camino.nodo;
import static com.aulaquest.roadmap.Camino.nodoDeDesafio;
import static com.aulaquest.roadmap.Camino.nodos;
import static com.aulaquest.roadmap.Camino.seccion;
import static com.aulaquest.roadmap.Camino.secciones;
import static com.aulaquest.roadmap.Camino.y;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.MAP;

/** El camino de un alumno con su estado, su XP y su nivel (criterios 9, 19 y 26). */
@IntegrationTest
class ProgresoRoadmapIT {

	private static final Map<String, Object> CURVA = Map.of("level_1", 0, "level_2", 100, "level_3", 300);

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final DesafiosIT.Contenido contenido;
	private final XpCredits credits;
	private final StudentProgress progress;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbc;

	@Autowired
	ProgresoRoadmapIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			DesafiosIT.Contenido contenido, XpCredits credits, StudentProgress progress,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.contenido = contenido;
		this.credits = credits;
		this.progress = progress;
		this.transaction = new TransactionTemplate(transactions);
		this.jdbc = jdbc;
	}

	/** Criterios 9 y 19: cada estado, lo que falta, el contenido cerrado sin enlace, la XP y el nivel. */
	@Test
	void el_alumno_ve_cada_nodo_con_su_estado_su_xp_y_su_nivel() {
		TestOrganization escuela = organizations.create();
		Desafios.parametro(escuela, "PAR-09", CURVA);
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		RestTestClient docente = curso.docente();

		UUID s1 = seccion(docente, cohorte, "Unidad 1");
		UUID a = nodoDeDesafio(docente, s1, publicado(curso, contenido, Map.of("xp", 40, "mandatory", true), 100));
		UUID b = nodoDeDesafio(docente, s1, publicado(curso, contenido, Map.of("xp", 60, "mandatory", true), 100));
		UUID conXp = Desafios.id(crearNodo(docente, s1, Map.of("type", "CHALLENGE", "challengeId",
				publicado(curso, contenido, Map.of()), "rule", conXp(500))).expectStatus().isCreated());
		UUID vence = publicado(curso, contenido, Map.of("dueAt", Instant.now().plus(1, ChronoUnit.DAYS).toString()));
		UUID vencido = nodoDeDesafio(docente, s1, vence);
		UUID borrador = nodoDeDesafio(docente, s1, Desafios.crear(docente, cohorte, Map.of()));
		UUID futuro = Desafios.id(crearNodo(docente, s1, Map.of("type", "CHALLENGE", "challengeId",
				publicado(curso, contenido, Map.of()), "availableFrom", Instant.now().plus(1, ChronoUnit.DAYS).toString()))
				.expectStatus().isCreated());
		UUID libre = nodoDeDesafio(docente, s1, publicado(curso, contenido, Map.of()));
		UUID lectura = Desafios.id(crearNodo(docente, s1, Map.of("title", "Lectura", "description", "Leer el apunte",
				"resourceUrl", "https://example.org/apunte")).expectStatus().isCreated());
		UUID cerrada = Desafios.id(crearNodo(docente, s1, Map.of("title", "Cerrada", "description", "Secreto",
				"resourceUrl", "https://example.org/secreto", "rule", y(nodo(conXp)))).expectStatus().isCreated());
		UUID s2 = Desafios.id(Camino.crearSeccion(docente, cohorte, Map.of("name", "Unidad 2", "position", 1,
				"rule", y(Camino.seccionHoja(s1)))).expectStatus().isCreated());
		jdbc.update("UPDATE challenges_challenge SET due_at = now() - interval '1 minute' WHERE id = ?", vence);

		intentar(curso.alumno(), desafioDe(a));
		intentar(curso.alumno(), desafioDe(b));
		Map<String, Object> camino = body(mio(curso.alumno(), cohorte).expectStatus().isOk());

		assertThat(camino).containsEntry("cohortId", cohorte.toString())
				.containsEntry("studentId", curso.alumnoId().toString());
		assertThat(camino.get("xp")).isEqualTo(Map.of("challenges", 100, "credited", 0, "total", 100));
		assertThat(camino.get("level")).isEqualTo(Map.of("level", 2, "xpRequired", 100, "nextLevelXp", 300,
				"xpToNextLevel", 200, "maxLevel", false));
		Map<String, Map<String, Object>> nodos = nodos(camino);
		assertThat(nodos.get(a.toString())).containsEntry("state", "PASSED").containsEntry("mandatory", true);
		assertThat(nodos.get(b.toString())).containsEntry("state", "PASSED");
		assertThat(nodos.get(conXp.toString())).containsEntry("state", "LOCKED").containsEntry("missing",
				Map.of("nodes", List.of(), "sections", List.of(), "xp", 400, "reason", "RULE_NOT_MET"));
		assertThat(nodos.get(vencido.toString())).containsEntry("state", "CLOSED");
		assertThat(nodos.get(borrador.toString())).containsEntry("state", "UNAVAILABLE");
		assertThat(nodos.get(futuro.toString())).containsEntry("state", "NOT_YET_OPEN");
		assertThat(nodos.get(libre.toString())).containsEntry("state", "AVAILABLE").containsEntry("missing", null);
		assertThat(nodos.get(lectura.toString())).containsEntry("state", "AVAILABLE")
				.containsEntry("description", "Leer el apunte").containsEntry("resourceUrl", "https://example.org/apunte");
		// Un contenido cerrado no muestra su descripción ni su enlace.
		assertThat(nodos.get(cerrada.toString())).containsEntry("state", "LOCKED").containsEntry("description", null)
				.containsEntry("resourceUrl", null).containsEntry("title", "Cerrada");
		Map<String, Map<String, Object>> secciones = secciones(camino);
		// Los dos obligatorios están aprobados: la sección está completa y abre la que la pide.
		assertThat(secciones.get(s1.toString())).containsEntry("state", "OPEN").containsEntry("complete", true);
		assertThat(secciones.get(s2.toString())).containsEntry("state", "OPEN");

		// Lo acreditado suma al nivel (criterio 19 con 300: nivel 3 y sin siguiente).
		acreditar(escuela, cohorte, curso.alumnoId(), 200);
		assertThat(body(mio(curso.alumno(), cohorte).expectStatus().isOk()).get("level")).asInstanceOf(MAP)
				.containsEntry("level", 3).containsEntry("xpRequired", 300).containsEntry("nextLevelXp", null)
				.containsEntry("xpToNextLevel", null).containsEntry("maxLevel", true);
		var vista = TenantScope.call(escuela.id(), () -> progress.of(cohorte, curso.alumnoId()));
		assertThat(vista.challengeXp()).isEqualTo(100);
		assertThat(vista.creditedXp()).isEqualTo(200);
		assertThat(vista.totalXp()).isEqualTo(300);
		assertThat(vista.level()).isEqualTo(3);
	}

	/** Criterio 19: con 99 de XP, nivel 1; sin camino, la XP y el nivel igual. */
	@Test
	void sin_camino_el_alumno_ve_su_xp_y_su_nivel() {
		TestOrganization escuela = organizations.create();
		Desafios.parametro(escuela, "PAR-09", CURVA);
		Desafios.Curso curso = Desafios.curso(escuela);
		intentar(curso.alumno(), publicado(curso, contenido, Map.of("xp", 100), 99));

		Map<String, Object> camino = body(mio(curso.alumno(), curso.cohorte().id()).expectStatus().isOk());

		assertThat(camino.get("sections")).isEqualTo(List.of());
		assertThat(camino.get("xp")).isEqualTo(Map.of("challenges", 99, "credited", 0, "total", 99));
		assertThat(camino.get("level")).isEqualTo(Map.of("level", 1, "xpRequired", 0, "nextLevelXp", 100,
				"xpToNextLevel", 1, "maxLevel", false));
	}

	/** Criterio 9: un alumno pendiente, retirado o de otra cohorte recibe 403. */
	@Test
	void solo_el_alumno_validado_ve_su_camino() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		seccion(curso.docente(), cohorte, "Unidad 1");

		Desafios.Cuenta pendiente = desafios.cuenta(escuela, Role.STUDENT, "Pendiente");
		Desafios.inscribir(pendiente.client(), curso.cohorte(), "P-1");
		Desafios.Cuenta retirado = desafios.cuenta(escuela, Role.STUDENT, "Retirado");
		Desafios.retirar(curso.docente(), Desafios.validado(curso.docente(), retirado.client(), curso.cohorte(), "R-1"));
		Desafios.Cuenta deOtra = desafios.cuenta(escuela, Role.STUDENT, "Otra");
		Desafios.validado(curso.docente(), deOtra.client(), Desafios.cohorteActiva(curso.docente()), "O-1");

		for (RestTestClient alumno : List.of(pendiente.client(), retirado.client(), deOtra.client())) {
			problema(mio(alumno, cohorte), 403, "forbidden");
		}
		problema(mio(curso.docente(), cohorte), 403, "forbidden");
		mio(curso.alumno(), cohorte).expectStatus().isOk();
	}

	/** Criterio 26: el personal docente con papel y el administrador ven el camino de un alumno; el gestor no. */
	@Test
	void el_docente_con_papel_y_el_administrador_ven_el_camino_de_un_alumno() {
		TestOrganization escuela = organizations.create();
		Desafios.parametro(escuela, "PAR-09", CURVA);
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID s1 = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID a = nodoDeDesafio(curso.docente(), s1, publicado(curso, contenido, Map.of("xp", 40), 100));
		intentar(curso.alumno(), desafioDe(a));

		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta gestorConPapel = desafios.cuenta(escuela, Role.GESTOR, "Gestora");
		Desafios.asignar(curso.docente(), curso.cohorte(), gestorConPapel.id(), "GESTOR");
		Desafios.Cuenta sinPapel = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		Desafios.Cuenta otroAlumno = desafios.cuenta(escuela, Role.STUDENT, "Compañera");
		Desafios.validado(curso.docente(), otroAlumno.client(), curso.cohorte(), "C-1");

		for (RestTestClient personal : List.of(curso.docente(), lector.client(), escuela.as(Role.ADMIN))) {
			Map<String, Object> camino = body(deAlumno(personal, cohorte, curso.alumnoId()).expectStatus().isOk());
			assertThat(camino).containsEntry("studentId", curso.alumnoId().toString());
			assertThat(camino.get("xp")).isEqualTo(Map.of("challenges", 40, "credited", 0, "total", 40));
			assertThat(nodos(camino).get(a.toString())).containsEntry("state", "PASSED");
		}
		for (RestTestClient sinAcceso : List.of(escuela.as(Role.GESTOR), gestorConPapel.client(), sinPapel.client(),
				otroAlumno.client(), curso.alumno())) {
			problema(deAlumno(sinAcceso, cohorte, curso.alumnoId()), 403, "forbidden");
		}
		// Quien no cursa la cohorte no tiene camino en ella.
		problema(deAlumno(curso.docente(), cohorte, sinPapel.id()), 404, "not-found");
	}

	private UUID desafioDe(UUID nodo) {
		return jdbc.queryForObject("SELECT challenge_id FROM roadmap_node WHERE id = ?", UUID.class, nodo);
	}

	private void acreditar(TestOrganization escuela, UUID cohorte, UUID alumno, int xp) {
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(status -> credits
				.credit(new XpCredit(cohorte, alumno, XpSource.MARKET_CHEST, UUID.randomUUID(), xp))));
	}
}
