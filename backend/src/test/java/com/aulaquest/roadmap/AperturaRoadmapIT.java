package com.aulaquest.roadmap;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.platform.spi.tenant.TenantScope;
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

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static com.aulaquest.roadmap.Camino.conXp;
import static com.aulaquest.roadmap.Camino.crearNodo;
import static com.aulaquest.roadmap.Camino.mio;
import static com.aulaquest.roadmap.Camino.nodo;
import static com.aulaquest.roadmap.Camino.nodos;
import static com.aulaquest.roadmap.Camino.o;
import static com.aulaquest.roadmap.Camino.reemplazarNodo;
import static com.aulaquest.roadmap.Camino.reemplazarSeccion;
import static com.aulaquest.roadmap.Camino.seccion;
import static com.aulaquest.roadmap.Camino.seccionHoja;
import static com.aulaquest.roadmap.Camino.y;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Abrir un desafío que está en el camino, por la API de {@code challenges} (criterios 10 a 18). El instante exacto de
 * la apertura del criterio 14 está en {@code ProgressEvaluatorTest}, con la hora fija.
 */
@IntegrationTest
class AperturaRoadmapIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final XpCredits credits;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbc;

	@Autowired
	AperturaRoadmapIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, XpCredits credits,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.credits = credits;
		this.transaction = new TransactionTemplate(transactions);
		this.jdbc = jdbc;
	}

	/** Criterio 10. */
	@Test
	void sin_aprobar_a_no_se_abre_b_y_despues_si() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID s = seccion(curso.docente(), curso.cohorte().id(), "Unidad 1");
		UUID a = publicado(curso, contenido, Map.of(), 100);
		UUID nodoA = Camino.nodoDeDesafio(curso.docente(), s, a);
		// B ya tiene un intento desaprobado: el próximo pondría una vida en juego.
		UUID b = publicado(curso, contenido, Map.of(), 0, 100);
		UUID nodoB = Camino.nodoDeDesafio(curso.docente(), s, b);
		intentar(curso.alumno(), b);
		reemplazarNodo(curso.docente(), nodoB, Map.of("sectionId", s, "rule", y(nodo(nodoA)))).expectStatus().isOk();

		Map<String, Object> problema = body(abrir(curso.alumno(), b).expectStatus().isEqualTo(409));
		assertThat(problema).containsEntry("type", Desafios.PROBLEM + "challenge-locked")
				.containsEntry("reason", "RULE_NOT_MET");
		assertThat(intentos(b)).isEqualTo(1);
		assertThat(vidasReservadas(curso)).isZero();

		intentar(curso.alumno(), a);
		assertThat(body(abrir(curso.alumno(), b).expectStatus().isCreated())).containsEntry("number", 2)
				.containsEntry("lifeAtStake", true);
		assertThat(vidasReservadas(curso)).isEqualTo(1);
	}

	/** Criterio 11. */
	@Test
	void un_or_de_dos_nodos_se_cumple_con_uno() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID s = seccion(curso.docente(), curso.cohorte().id(), "Unidad 1");
		UUID a = publicado(curso, contenido, Map.of(), 100);
		UUID nodoA = Camino.nodoDeDesafio(curso.docente(), s, a);
		UUID nodoB = Camino.nodoDeDesafio(curso.docente(), s, publicado(curso, contenido, Map.of()));
		UUID c = publicado(curso, contenido, Map.of());
		nodoConRegla(curso, s, c, o(nodo(nodoA), nodo(nodoB)));

		problema(abrir(curso.alumno(), c), 409, "challenge-locked");
		intentar(curso.alumno(), a);
		abrir(curso.alumno(), c).expectStatus().isCreated();
	}

	/** Criterio 12: la XP de la regla es la de desafíos; la acreditada no cuenta. */
	@Test
	void la_xp_minima_cuenta_solo_la_de_desafios() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID s = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID conMinimo = publicado(curso, contenido, Map.of());
		UUID nodoConMinimo = nodoConRegla(curso, s, conMinimo, conXp(200));
		intentar(curso.alumno(), publicado(curso, contenido, Map.of("xp", 199), 100));
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(status -> credits.credit(
				new XpCredit(cohorte, curso.alumnoId(), XpSource.MARKET_CHEST, UUID.randomUUID(), 1000))));

		Map<String, Object> bloqueado = nodos(body(mio(curso.alumno(), cohorte).expectStatus().isOk()))
				.get(nodoConMinimo.toString());
		assertThat(bloqueado).containsEntry("state", "LOCKED");
		assertThat(bloqueado.get("missing")).isEqualTo(Map.of("nodes", java.util.List.of(), "sections",
				java.util.List.of(), "xp", 1, "reason", "RULE_NOT_MET"));
		problema(abrir(curso.alumno(), conMinimo), 409, "challenge-locked");

		intentar(curso.alumno(), publicado(curso, contenido, Map.of("xp", 1), 100));
		assertThat(nodos(body(mio(curso.alumno(), cohorte).expectStatus().isOk())).get(nodoConMinimo.toString()))
				.containsEntry("state", "AVAILABLE");
		abrir(curso.alumno(), conMinimo).expectStatus().isCreated();
	}

	/** Criterio 13. */
	@Test
	void la_seccion_se_completa_con_los_obligatorios() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID s1 = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID obligatorio = publicado(curso, contenido, Map.of("mandatory", true), 100);
		Camino.nodoDeDesafio(curso.docente(), s1, obligatorio);
		Camino.nodoDeDesafio(curso.docente(), s1, publicado(curso, contenido, Map.of()));
		crearNodo(curso.docente(), s1, Map.of("type", "CHALLENGE", "livesPolicy", "RECOVERY", "challengeId",
				publicado(curso, contenido, Map.of("mandatory", true)))).expectStatus().isCreated();
		UUID s2 = seccionQuePide(curso, s1);
		UUID enS2 = publicado(curso, contenido, Map.of());
		Camino.nodoDeDesafio(curso.docente(), s2, enS2);
		UUID sinObligatorios = seccion(curso.docente(), cohorte, "Optativa");
		Camino.nodoDeDesafio(curso.docente(), sinObligatorios, publicado(curso, contenido, Map.of()));
		UUID enS4 = publicado(curso, contenido, Map.of());
		Camino.nodoDeDesafio(curso.docente(), seccionQuePide(curso, sinObligatorios), enS4);

		problema(abrir(curso.alumno(), enS2), 409, "challenge-locked");
		abrir(curso.alumno(), enS4).expectStatus().isCreated();
		intentar(curso.alumno(), obligatorio);
		abrir(curso.alumno(), enS2).expectStatus().isCreated();
	}

	/** Criterio 14: una apertura en el futuro, en el nodo o en la sección; ya pasada, abre. */
	@Test
	void antes_de_la_apertura_no_se_abre() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		String manana = Instant.now().plus(1, ChronoUnit.DAYS).toString();
		UUID s1 = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID enNodo = publicado(curso, contenido, Map.of());
		UUID nodoConApertura = Desafios.id(crearNodo(curso.docente(), s1, Map.of("type", "CHALLENGE", "challengeId", enNodo,
				"availableFrom", manana)).expectStatus().isCreated());
		UUID s2 = Desafios.id(Camino.crearSeccion(curso.docente(), cohorte, Map.of("name", "Unidad 2", "availableFrom",
				manana)).expectStatus().isCreated());
		UUID enSeccion = publicado(curso, contenido, Map.of());
		Camino.nodoDeDesafio(curso.docente(), s2, enSeccion);

		assertThat(body(abrir(curso.alumno(), enNodo).expectStatus().isEqualTo(409))).containsEntry("reason", "NOT_YET_OPEN");
		assertThat(body(abrir(curso.alumno(), enSeccion).expectStatus().isEqualTo(409))).containsEntry("reason",
				"NOT_YET_OPEN");

		String recien = Instant.now().minusSeconds(1).toString();
		reemplazarNodo(curso.docente(), nodoConApertura, Map.of("sectionId", s1, "availableFrom", recien)).expectStatus()
				.isOk();
		reemplazarSeccion(curso.docente(), s2, Map.of("name", "Unidad 2", "availableFrom", recien)).expectStatus().isOk();
		abrir(curso.alumno(), enNodo).expectStatus().isCreated();
		abrir(curso.alumno(), enSeccion).expectStatus().isCreated();
	}

	/** Criterio 15: el vencimiento lo sigue mirando {@code challenges}. */
	@Test
	void un_desafio_vencido_queda_cerrado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID s = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID vence = publicado(curso, contenido, Map.of("dueAt", Instant.now().plus(1, ChronoUnit.DAYS).toString()));
		UUID nodoVencido = Camino.nodoDeDesafio(curso.docente(), s, vence);
		jdbc.update("UPDATE challenges_challenge SET due_at = now() - interval '1 minute' WHERE id = ?", vence);

		assertThat(nodos(body(mio(curso.alumno(), cohorte).expectStatus().isOk())).get(nodoVencido.toString()))
				.containsEntry("state", "CLOSED");
		problema(abrir(curso.alumno(), vence), 409, "challenge-not-open");
	}

	/** Criterio 16. */
	@Test
	void un_desafio_fuera_del_camino_se_abre_como_siempre() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID s = seccion(curso.docente(), curso.cohorte().id(), "Unidad 1");
		UUID nodoA = Camino.nodoDeDesafio(curso.docente(), s, publicado(curso, contenido, Map.of()));
		nodoConRegla(curso, s, publicado(curso, contenido, Map.of()), y(nodo(nodoA)));
		reemplazarSeccion(curso.docente(), s, Map.of("name", "Unidad 1", "rule", conXp(1_000))).expectStatus().isOk();

		abrir(curso.alumno(), publicado(curso, contenido, Map.of())).expectStatus().isCreated();
	}

	/** Criterio 17. */
	@Test
	void un_obligatorio_archivado_sin_aprobar_no_traba() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID s1 = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID archivado = publicado(curso, contenido, Map.of("mandatory", true));
		UUID nodoArchivado = Camino.nodoDeDesafio(curso.docente(), s1, archivado);
		UUID s2 = seccionQuePide(curso, s1);
		UUID enS2 = publicado(curso, contenido, Map.of());
		Camino.nodoDeDesafio(curso.docente(), s2, enS2);
		UUID pideElArchivado = publicado(curso, contenido, Map.of());
		nodoConRegla(curso, s1, pideElArchivado, y(nodo(nodoArchivado)));
		problema(abrir(curso.alumno(), enS2), 409, "challenge-locked");

		Desafios.archivar(curso.docente(), archivado).expectStatus().isOk();

		abrir(curso.alumno(), enS2).expectStatus().isCreated();
		abrir(curso.alumno(), pideElArchivado).expectStatus().isCreated();
	}

	/** Criterio 18: retomar el intento abierto no le pregunta al camino. */
	@Test
	void retomar_el_intento_abierto_no_mira_la_regla_nueva() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID s = seccion(curso.docente(), curso.cohorte().id(), "Unidad 1");
		UUID nodoA = Camino.nodoDeDesafio(curso.docente(), s, publicado(curso, contenido, Map.of()));
		UUID b = publicado(curso, contenido, Map.of("timeLimitMinutes", 30));
		UUID nodoB = Camino.nodoDeDesafio(curso.docente(), s, b);
		Map<String, Object> abierto = body(abrir(curso.alumno(), b).expectStatus().isCreated());

		reemplazarNodo(curso.docente(), nodoB, Map.of("sectionId", s, "rule", y(nodo(nodoA)))).expectStatus().isOk();

		assertThat(body(abrir(curso.alumno(), b).expectStatus().isOk()).get("id")).isEqualTo(abierto.get("id"));
	}

	private UUID nodoConRegla(Desafios.Curso curso, UUID seccion, UUID desafio, Map<String, Object> regla) {
		return Desafios.id(crearNodo(curso.docente(), seccion, Map.of("type", "CHALLENGE", "challengeId", desafio,
				"rule", regla)).expectStatus().isCreated());
	}

	private static UUID seccionQuePide(Desafios.Curso curso, UUID pedida) {
		return Desafios.id(Camino.crearSeccion(curso.docente(), curso.cohorte().id(), Map.of("name", "Siguiente",
				"rule", y(seccionHoja(pedida)))).expectStatus().isCreated());
	}

	private int intentos(UUID desafio) {
		return jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ?", Integer.class, desafio);
	}

	private int vidasReservadas(Desafios.Curso curso) {
		return jdbc.queryForObject("SELECT coalesce(sum(reserved_lives), 0) FROM economy_account WHERE cohort_id = ?"
				+ " AND student_id = ?", Integer.class, curso.cohorte().id(), curso.alumnoId());
	}
}
