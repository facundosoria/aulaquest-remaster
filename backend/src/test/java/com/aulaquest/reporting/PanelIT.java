package com.aulaquest.reporting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.application.ActivityRecorder;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.reporting.Reportes.asignar;
import static com.aulaquest.reporting.Reportes.body;
import static com.aulaquest.reporting.Reportes.cohorteActiva;
import static com.aulaquest.reporting.Reportes.inscribir;
import static com.aulaquest.reporting.Reportes.panel;
import static com.aulaquest.reporting.Reportes.post;
import static com.aulaquest.reporting.Reportes.problema;
import static com.aulaquest.reporting.Reportes.validado;
import static org.assertj.core.api.Assertions.assertThat;

/** El panel del docente: criterios 5 a 9 y 19. El padrón sale de {@code courses}; la actividad, de {@link ActivityRecorder}. */
@IntegrationTest
class PanelIT {

	private final TestOrganizations organizations;
	private final Reportes reportes;
	private final ActivityRecorder recorder;
	private final JdbcTemplate jdbc;
	private final Clock clock;

	@Autowired
	PanelIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, ActivityRecorder recorder,
			JdbcTemplate jdbc, Clock clock) {
		this.organizations = organizations;
		this.reportes = new Reportes(accounts, http);
		this.recorder = recorder;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Una cohorte con tres alumnos validados (uno sin actividad), uno pendiente y uno retirado. */
	private record Escenario(TestOrganization escuela, Reportes.Cohorte cohorte, Reportes.Cuenta bueno,
			Reportes.Cuenta flojo, Reportes.Cuenta quieto) {
	}

	private Escenario escenario() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Reportes.Cohorte cohorte = cohorteActiva(docente);
		Reportes.Cuenta bueno = reportes.cuenta(escuela, Role.STUDENT, "Bueno");
		Reportes.Cuenta flojo = reportes.cuenta(escuela, Role.STUDENT, "Flojo");
		Reportes.Cuenta quieto = reportes.cuenta(escuela, Role.STUDENT, "Quieto");
		Reportes.Cuenta pendiente = reportes.cuenta(escuela, Role.STUDENT, "Pendiente");
		Reportes.Cuenta retirado = reportes.cuenta(escuela, Role.STUDENT, "Retirado");
		validado(docente, bueno, cohorte, "B-1");
		validado(docente, flojo, cohorte, "F-2");
		validado(docente, quieto, cohorte, "Q-3");
		inscribir(pendiente, cohorte, "P-4");
		UUID deRetirado = validado(docente, retirado, cohorte, "R-5");
		post(docente, Reportes.COURSES + "/enrollments/{id}/withdraw", Map.of("reason", "se fue"), deRetirado)
				.expectStatus().isOk();

		Instant haceUnaHora = clock.instant().minus(Duration.ofHours(1));
		TenantScope.run(escuela.id(), () -> {
			for (int i = 0; i < 10; i++) {
				recorder.attempted(cohorte.id(), bueno.id(), haceUnaHora);
				recorder.settled(cohorte.id(), bueno.id(), i < 7, haceUnaHora);
			}
			for (int i = 0; i < 3; i++) {
				recorder.attempted(cohorte.id(), flojo.id(), haceUnaHora);
				recorder.settled(cohorte.id(), flojo.id(), false, haceUnaHora);
			}
			recorder.livesExhausted(cohorte.id(), flojo.id(), haceUnaHora);
			// El pendiente y el retirado tienen actividad, pero no cursan: no aparecen.
			recorder.attempted(cohorte.id(), pendiente.id(), haceUnaHora);
			recorder.attempted(cohorte.id(), retirado.id(), haceUnaHora);
		});
		return new Escenario(escuela, cohorte, bueno, flojo, quieto);
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> alumnos(Map<String, Object> panel) {
		return (List<Map<String, Object>>) panel.get("students");
	}

	private static Map<String, Object> fila(Map<String, Object> panel, Reportes.Cuenta alumno) {
		return alumnos(panel).stream().filter(row -> row.get("accountId").equals(alumno.id().toString())).findFirst()
				.orElseThrow();
	}

	/** Criterios 5 y 9. */
	@Test
	void el_docente_asignado_ve_a_los_validados_con_su_actividad_y_su_riesgo() {
		Escenario e = escenario();

		Map<String, Object> panel = body(panel(e.escuela().as(Role.PROFESSOR), e.cohorte().id()).expectStatus().isOk());

		assertThat(panel).containsEntry("cohortId", e.cohorte().id().toString());
		assertThat((String) panel.get("cohortName")).startsWith("Materia ");
		assertThat(alumnos(panel)).extracting(row -> row.get("accountId"))
				.containsExactly(e.bueno().id().toString(), e.flojo().id().toString(), e.quieto().id().toString());
		assertThat(fila(panel, e.bueno())).containsEntry("firstNames", "Otra").containsEntry("lastNames", "Bueno")
				.containsEntry("studentNumber", "B-1").containsEntry("attempts", 10).containsEntry("challengesPassed", 7)
				.containsEntry("challengesFailed", 3).containsEntry("livesExhausted", 0)
				.containsEntry("riskLevel", "GREEN").containsEntry("riskFactors", List.of("APPROVAL_RATE_GE_70"));
		assertThat(fila(panel, e.bueno()).get("lastActivityAt")).isNotNull();
		assertThat(fila(panel, e.bueno()).get("enrolledAt")).isNotNull();
		assertThat(fila(panel, e.flojo())).containsEntry("challengesFailed", 3).containsEntry("livesExhausted", 1)
				.containsEntry("riskLevel", "RED").containsEntry("riskFactors", List.of("FAILURE_RATE_GT_60"));
		assertThat(fila(panel, e.quieto())).containsEntry("attempts", 0).containsEntry("lastActivityAt", null)
				.containsEntry("riskLevel", "GREEN").containsEntry("riskFactors", List.of("INSUFFICIENT_SAMPLE"));
		assertThat(panel.get("riskDistribution")).isEqualTo(Map.of("GREEN", 2, "YELLOW", 0, "RED", 1));
		// 7 aprobados de 13 resueltos.
		assertThat(new BigDecimal(panel.get("approvalRate").toString())).isEqualByComparingTo("53.85");
	}

	@Test
	void una_cohorte_sin_alumnos_tiene_el_panel_vacio_y_sin_tasa() {
		TestOrganization escuela = organizations.create();
		Reportes.Cohorte cohorte = cohorteActiva(escuela.as(Role.PROFESSOR));

		Map<String, Object> panel = body(panel(escuela.as(Role.PROFESSOR), cohorte.id()).expectStatus().isOk());

		assertThat(alumnos(panel)).isEmpty();
		assertThat(panel.get("riskDistribution")).isEqualTo(Map.of("GREEN", 0, "YELLOW", 0, "RED", 0));
		assertThat(panel).containsEntry("approvalRate", null);
	}

	/** Criterio 6, con los papeles de la cohorte. */
	@Test
	void sin_asignacion_es_403_y_una_cohorte_ajena_o_inexistente_es_404() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Reportes.Cohorte cohorte = cohorteActiva(docente);
		Reportes.Cuenta otroDocente = reportes.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		Reportes.Cuenta lector = reportes.cuenta(escuela, Role.PROFESSOR, "Lector");
		asignar(docente, cohorte, lector.id(), "PROFESSOR_READ_ONLY");

		problema(panel(otroDocente.client(), cohorte.id()), 403, "forbidden");
		panel(lector.client(), cohorte.id()).expectStatus().isOk();

		TestOrganization otra = organizations.create();
		problema(panel(otra.as(Role.PROFESSOR), cohorte.id()), 404, "not-found");
		problema(panel(otra.as(Role.ADMIN), cohorte.id()), 404, "not-found");
		problema(panel(docente, UUID.randomUUID()), 404, "not-found");
	}

	@Test
	void el_gestor_ve_solo_donde_esta_asignado_como_gestor() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Reportes.Cohorte comoGestor = cohorteActiva(docente);
		Reportes.Cohorte comoDocente = cohorteActiva(docente);
		Reportes.Cohorte ninguna = cohorteActiva(docente);
		UUID gestor = escuela.user(Role.GESTOR).id();
		asignar(docente, comoGestor, gestor, "GESTOR");
		asignar(docente, comoDocente, gestor, "PROFESSOR");

		panel(escuela.as(Role.GESTOR), comoGestor.id()).expectStatus().isOk();
		problema(panel(escuela.as(Role.GESTOR), comoDocente.id()), 403, "forbidden");
		problema(panel(escuela.as(Role.GESTOR), ninguna.id()), 403, "forbidden");
	}

	/** Criterio 7. */
	@Test
	void el_administrador_ve_cualquier_cohorte_de_su_organizacion_sin_estar_asignado() {
		Escenario e = escenario();

		Map<String, Object> panel = body(panel(e.escuela().as(Role.ADMIN), e.cohorte().id()).expectStatus().isOk());

		assertThat(alumnos(panel)).hasSize(3);
	}

	/** Criterio 8. */
	@Test
	void el_alumno_recibe_403_aunque_curse_la_cohorte() {
		Escenario e = escenario();

		problema(panel(e.bueno().client(), e.cohorte().id()), 403, "forbidden");
		problema(panel(e.escuela().as(Role.STUDENT), e.cohorte().id()), 403, "forbidden");
	}

	/** Criterio 19: el riesgo se calcula al pedir el panel, sin que corra nada en el medio. */
	@Test
	void si_pasan_los_dias_sin_actividad_el_panel_muestra_el_riesgo_nuevo() {
		Escenario e = escenario();
		RestTestClient docente = e.escuela().as(Role.PROFESSOR);
		assertThat(fila(body(panel(docente, e.cohorte().id()).expectStatus().isOk()), e.bueno()))
				.containsEntry("riskLevel", "GREEN");

		// Corre las fechas como si hubieran pasado los días: 11 desde la última actividad del bueno, 6
		// desde la inscripción del que nunca hizo nada.
		jdbc.update("update reporting_student_activity set last_activity_at = last_activity_at - interval '11 days' "
				+ "where organization_id = ? and account_id = ?", e.escuela().id(), e.bueno().id());
		jdbc.update("update courses_enrollment set enrolled_at = enrolled_at - interval '6 days' "
				+ "where organization_id = ? and account_id = ?", e.escuela().id(), e.quieto().id());

		Map<String, Object> panel = body(panel(docente, e.cohorte().id()).expectStatus().isOk());
		assertThat(fila(panel, e.bueno())).containsEntry("riskLevel", "RED")
				.containsEntry("riskFactors", List.of("INACTIVITY_GT_10_DAYS"));
		assertThat(fila(panel, e.quieto())).containsEntry("riskLevel", "YELLOW")
				.containsEntry("riskFactors", List.of("INACTIVITY_5_TO_10_DAYS", "INSUFFICIENT_SAMPLE"));
		assertThat(panel.get("riskDistribution")).isEqualTo(Map.of("GREEN", 0, "YELLOW", 1, "RED", 2));
	}
}
