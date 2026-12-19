package com.aulaquest.reporting;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.application.ActivityRecorder;
import com.aulaquest.reporting.application.AlertEvaluator;
import com.aulaquest.reporting.application.AlertService;
import com.aulaquest.reporting.application.AlertView;
import com.aulaquest.reporting.domain.Alert;
import com.aulaquest.reporting.domain.AlertThreshold;
import com.aulaquest.reporting.domain.ReportingPermissions;
import com.aulaquest.reporting.domain.alert.ThresholdSettings;
import com.aulaquest.reporting.domain.port.AlertThresholds;
import com.aulaquest.reporting.domain.port.Alerts;
import com.aulaquest.reporting.domain.risk.Indicator;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.reporting.Reportes.BASE;
import static com.aulaquest.reporting.Reportes.asignar;
import static com.aulaquest.reporting.Reportes.body;
import static com.aulaquest.reporting.Reportes.cohorteActiva;
import static com.aulaquest.reporting.Reportes.get;
import static com.aulaquest.reporting.Reportes.id;
import static com.aulaquest.reporting.Reportes.items;
import static com.aulaquest.reporting.Reportes.list;
import static com.aulaquest.reporting.Reportes.post;
import static com.aulaquest.reporting.Reportes.problema;
import static com.aulaquest.reporting.Reportes.put;
import static com.aulaquest.reporting.Reportes.validado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Umbrales y alertas: criterios 10 a 18, con la base y la evaluación de verdad. */
@IntegrationTest
class AlertasIT {

	private final TestOrganizations organizations;
	private final Reportes reportes;
	private final ActivityRecorder recorder;
	private final AlertEvaluator evaluator;
	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final ObjectProvider<ScheduledTaskHolder> schedulers;
	private final AlertService alertService;
	private final AlertThresholds thresholds;
	private final Alerts alerts;
	private final TransactionTemplate transaction;

	@Autowired
	AlertasIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, ActivityRecorder recorder,
			AlertEvaluator evaluator, JdbcTemplate jdbc, Clock clock, ObjectProvider<ScheduledTaskHolder> schedulers,
			AlertService alertService, AlertThresholds thresholds, Alerts alerts, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.reportes = new Reportes(accounts, http);
		this.recorder = recorder;
		this.evaluator = evaluator;
		this.jdbc = jdbc;
		this.clock = clock;
		this.schedulers = schedulers;
		this.alertService = alertService;
		this.thresholds = thresholds;
		this.alerts = alerts;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Una cohorte activa de la organización con {@code n} alumnos validados, sin actividad. */
	private record Curso(TestOrganization escuela, Reportes.Cohorte cohorte, List<Reportes.Cuenta> alumnos) {
	}

	private Curso curso(TestOrganization escuela, int n) {
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Reportes.Cohorte cohorte = cohorteActiva(docente);
		List<Reportes.Cuenta> alumnos = new java.util.ArrayList<>();
		for (int i = 0; i < n; i++) {
			Reportes.Cuenta alumno = reportes.cuenta(escuela, Role.STUDENT, "Alumno" + i);
			validado(docente, alumno, cohorte, "L-" + i);
			alumnos.add(alumno);
		}
		return new Curso(escuela, cohorte, alumnos);
	}

	/** Resuelve desafíos: con tres fallados el alumno queda en rojo; con siete aprobados más, vuelve al verde. */
	private void resolvio(Curso curso, Reportes.Cuenta alumno, int aprobados, int fallados) {
		Instant recien = clock.instant().minus(Duration.ofMinutes(5));
		TenantScope.run(curso.escuela().id(), () -> {
			for (int i = 0; i < aprobados + fallados; i++) {
				recorder.attempted(curso.cohorte().id(), alumno.id(), recien);
				recorder.settled(curso.cohorte().id(), alumno.id(), i < aprobados, recien);
			}
		});
	}

	private static Map<String, Object> umbral(String indicator, UUID cohortId, Object min, Object max, Object duracion) {
		Map<String, Object> umbral = new HashMap<>();
		umbral.put("indicator", indicator);
		umbral.put("cohortId", cohortId);
		umbral.put("minValue", min);
		umbral.put("maxValue", max);
		umbral.put("durationMinutes", duracion);
		return umbral;
	}

	private static RestTestClient.ResponseSpec crear(RestTestClient client, Map<String, Object> umbral) {
		return post(client, BASE + "/alert-thresholds", umbral);
	}

	private static List<Map<String, Object>> evaluar(RestTestClient admin) {
		return list(post(admin, BASE + "/alerts/evaluate", Map.of()).expectStatus().isOk());
	}

	private static List<Map<String, Object>> alertas(RestTestClient client, String query) {
		return items(get(client, BASE + "/alerts" + query).expectStatus().isOk());
	}

	private static BigDecimal valor(Map<String, Object> alerta) {
		return new BigDecimal(alerta.get("currentValue").toString());
	}

	/** Corre hacia atrás la ventana de la duración, como si hubieran pasado 30 minutos fuera de rango. */
	private void pasan30Minutos(UUID umbral) {
		assertThat(jdbc.update("update reporting_alert_breach set breach_since = breach_since - interval '30 minutes' "
				+ "where threshold_id = ?", umbral)).isEqualTo(1);
	}

	/**
	 * Abre una transacción en otro hilo, corre {@code toma} (que deja una fila tomada) y suelta
	 * {@code pedido}. Mientras el pedido espera esa fila (o pasa un segundo, si no la espera), corre
	 * {@code mientras} en la misma transacción y la confirma. Devuelve lo que respondió el pedido.
	 */
	private <T> T conOtraTransaccion(TestOrganization escuela, Runnable toma, Runnable mientras, Supplier<T> pedido)
			throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CompletableFuture<T> respuesta = new CompletableFuture<>();
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> otra = hilos.submit(() -> TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> {
				toma.run();
				tomada.countDown();
				try {
					respuesta.get(1, TimeUnit.SECONDS);
				} catch (TimeoutException esperado) {
					// El pedido está esperando la fila: se sigue.
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
				mientras.run();
			})));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			hilos.submit(() -> {
				try {
					respuesta.complete(pedido.get());
				} catch (Throwable e) {
					respuesta.completeExceptionally(e);
				}
			});
			otra.get(10, TimeUnit.SECONDS);
			return respuesta.get(10, TimeUnit.SECONDS);
		} finally {
			hilos.shutdownNow();
		}
	}

	/** Toma la fila del umbral, como una evaluación o un cambio que está en curso. */
	private Runnable tomar(UUID umbral) {
		return () -> thresholds.findForUpdateById(umbral).orElseThrow();
	}

	/** Criterio 10. */
	@Test
	void un_umbral_invalido_es_400_y_uno_repetido_409() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		UUID cohorte = cohorteActiva(escuela.as(Role.PROFESSOR)).id();

		problema(crear(admin, umbral("FAILURE_RATE", cohorte, null, null, null)), 400, "validation-error");
		problema(crear(admin, umbral("FAILURE_RATE", cohorte, 50, 40, null)), 400, "validation-error");
		problema(crear(admin, umbral("FAILURE_RATE", cohorte, null, 120, null)), 400, "validation-error");
		problema(crear(admin, umbral("FAILURE_RATE", cohorte, null, 20, 10)), 400, "validation-error");
		problema(crear(admin, umbral("NO_EXISTE", cohorte, null, 20, null)), 400, "validation-error");
		problema(crear(admin, umbral(null, cohorte, null, 20, null)), 400, "validation-error");
		// Una duración con decimales no se trunca: es 400.
		problema(crear(admin, umbral("FAILURE_RATE", cohorte, null, 20, 15.5)), 400, "validation-error");

		Map<String, Object> creado = body(crear(admin, umbral("FAILURE_RATE", cohorte, 5, 20, 30)).expectStatus()
				.isCreated());
		assertThat(creado).containsEntry("indicator", "FAILURE_RATE").containsEntry("cohortId", cohorte.toString())
				.containsEntry("enabled", true).containsEntry("durationMinutes", 30);
		problema(crear(admin, umbral("FAILURE_RATE", cohorte, null, 50, null)), 409, "conflict");
		// Otro indicador en la misma cohorte, o el mismo para todas, sí.
		crear(admin, umbral("DROPOUT_RATE", cohorte, null, 50, null)).expectStatus().isCreated();
		crear(admin, umbral("FAILURE_RATE", null, null, 50, null)).expectStatus().isCreated();
		problema(crear(admin, umbral("FAILURE_RATE", null, null, 60, null)), 409, "conflict");

		// Una cohorte de otra organización o inexistente no existe.
		UUID ajena = cohorteActiva(organizations.create().as(Role.PROFESSOR)).id();
		problema(crear(admin, umbral("INACTIVITY_DAYS", ajena, null, 5, null)), 404, "not-found");
		problema(crear(admin, umbral("INACTIVITY_DAYS", UUID.randomUUID(), null, 5, null)), 404, "not-found");
		assertThat(list(get(admin, BASE + "/alert-thresholds").expectStatus().isOk())).hasSize(3);
	}

	@Test
	void un_umbral_cambia_su_rango_se_apaga_y_se_borra_pero_no_cambia_de_indicador_ni_de_cohorte() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null))
				.expectStatus().isCreated());
		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> assertThat(alerta).containsEntry("status", "ACTIVE"));

		problema(put(admin, BASE + "/alert-thresholds/{id}", umbral("FAILURE_RATE", null, null, 50, null), umbral),
				400, "validation-error");
		problema(put(admin, BASE + "/alert-thresholds/{id}", umbral(null, UUID.randomUUID(), null, 50, null), umbral),
				400, "validation-error");
		Map<String, Object> cambiado = body(put(admin, BASE + "/alert-thresholds/{id}",
				umbral("DROPOUT_RATE", curso.cohorte().id(), 10, 100, 45), umbral).expectStatus().isOk());
		assertThat(cambiado).containsEntry("durationMinutes", 45).containsEntry("enabled", true);
		assertThat(new BigDecimal(cambiado.get("minValue").toString())).isEqualByComparingTo("10");
		problema(put(admin, BASE + "/alert-thresholds/{id}", umbral(null, null, 10, 100, 30.5), umbral), 400,
				"validation-error");

		// Apagarlo cierra su alerta abierta. La duración que no viene queda como estaba.
		Map<String, Object> apagar = umbral(null, null, 10, 100, null);
		apagar.put("enabled", false);
		assertThat(body(put(admin, BASE + "/alert-thresholds/{id}", apagar, umbral).expectStatus().isOk()))
				.containsEntry("enabled", false).containsEntry("durationMinutes", 45);
		assertThat(alertas(admin, "?status=ACTIVE&cohortId=" + curso.cohorte().id())).isEmpty();

		admin.delete().uri(BASE + "/alert-thresholds/{id}", umbral).exchange().expectStatus().isNoContent();
		problema(get(admin, BASE + "/alert-thresholds/{id}", umbral), 404, "not-found");
		problema(put(admin, BASE + "/alert-thresholds/{id}", umbral("DROPOUT_RATE", null, null, 50, null), umbral), 404,
				"not-found");
		assertThat(list(get(admin, BASE + "/alert-thresholds").expectStatus().isOk())).isEmpty();
		// Borrado, no frena a uno nuevo del mismo indicador; sus alertas cerradas quedan.
		crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null)).expectStatus().isCreated();
		assertThat(alertas(admin, "?status=RESOLVED")).singleElement()
				.satisfies(alerta -> assertThat(alerta).containsEntry("thresholdId", umbral.toString()));
	}

	/** Criterios 11 y 12. */
	@Test
	void con_dos_de_cinco_en_rojo_abre_una_alerta_una_sola_vez_y_se_cierra_sola_cuando_dejan_de_estarlo() {
		Curso curso = curso(organizations.create(), 5);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		resolvio(curso, curso.alumnos().get(0), 0, 3);
		resolvio(curso, curso.alumnos().get(1), 0, 3);
		UUID umbral = id(crear(admin, umbral("HIGH_RISK_STUDENTS_RATE", curso.cohorte().id(), null, 20, null))
				.expectStatus().isCreated());

		List<Map<String, Object>> primera = evaluar(admin);
		assertThat(primera).singleElement().satisfies(alerta -> {
			assertThat(alerta).containsEntry("status", "ACTIVE").containsEntry("thresholdId", umbral.toString())
					.containsEntry("indicator", "HIGH_RISK_STUDENTS_RATE")
					.containsEntry("cohortId", curso.cohorte().id().toString()).containsEntry("resolvedAt", null);
			assertThat(valor(alerta)).isEqualByComparingTo("40");
			assertThat(alerta.get("triggeredAt")).isNotNull();
			assertThat((String) alerta.get("details")).contains("40.00", "20.00");
		});
		evaluar(admin);
		assertThat(alertas(admin, "")).singleElement().satisfies(alerta -> assertThat(alerta)
				.containsEntry("id", primera.get(0).get("id")).containsEntry("status", "ACTIVE"));

		// Criterio 12: aprueban siete más cada uno (30% de fallos, 70% de aprobados) y dejan el rojo.
		resolvio(curso, curso.alumnos().get(0), 7, 0);
		resolvio(curso, curso.alumnos().get(1), 7, 0);
		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> {
			assertThat(alerta).containsEntry("id", primera.get(0).get("id")).containsEntry("status", "RESOLVED");
			assertThat(valor(alerta)).isEqualByComparingTo("0");
			assertThat(alerta.get("resolvedAt")).isNotNull();
		});
		assertThat(alertas(admin, "?status=ACTIVE")).isEmpty();
		assertThat(evaluar(admin)).isEmpty();
	}

	/** Criterio 13. */
	@Test
	void con_duracion_de_30_minutos_la_primera_evaluacion_no_abre_y_30_minutos_despues_si() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		resolvio(curso, curso.alumnos().get(0), 0, 3);
		UUID umbral = id(crear(admin, umbral("HIGH_RISK_STUDENTS_RATE", curso.cohorte().id(), null, 20, 30))
				.expectStatus().isCreated());

		assertThat(evaluar(admin)).isEmpty();
		assertThat(alertas(admin, "")).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from reporting_alert_breach where threshold_id = ?", Integer.class,
				umbral)).isEqualTo(1);

		// Pasan 30 minutos fuera de rango.
		jdbc.update("update reporting_alert_breach set breach_since = breach_since - interval '30 minutes' "
				+ "where threshold_id = ?", umbral);
		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> {
			assertThat(alerta).containsEntry("status", "ACTIVE");
			assertThat(valor(alerta)).isEqualByComparingTo("100");
		});
	}

	@Test
	void si_el_indicador_vuelve_al_rango_la_cuenta_de_la_duracion_empieza_de_nuevo() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		resolvio(curso, curso.alumnos().get(0), 0, 3);
		UUID umbral = id(crear(admin, umbral("HIGH_RISK_STUDENTS_RATE", curso.cohorte().id(), null, 20, 30))
				.expectStatus().isCreated());
		evaluar(admin);

		resolvio(curso, curso.alumnos().get(0), 7, 0);
		evaluar(admin);
		assertThat(jdbc.queryForObject("select count(*) from reporting_alert_breach where threshold_id = ?", Integer.class,
				umbral)).isZero();
	}

	/** Criterio 14. */
	@Test
	void un_umbral_de_todas_las_cohortes_mira_cada_cohorte_activa_por_separado() {
		TestOrganization escuela = organizations.create();
		Curso sinIntentos = curso(escuela, 2);
		Curso conIntentos = curso(escuela, 1);
		resolvio(conIntentos, conIntentos.alumnos().get(0), 1, 0);
		Curso vacia = curso(escuela, 0);
		RestTestClient admin = escuela.as(Role.ADMIN);
		crear(admin, umbral("DROPOUT_RATE", null, null, 50, null)).expectStatus().isCreated();

		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> {
			assertThat(alerta).containsEntry("cohortId", sinIntentos.cohorte().id().toString());
			assertThat(valor(alerta)).isEqualByComparingTo("100");
		});
		assertThat(alertas(admin, "?cohortId=" + conIntentos.cohorte().id())).isEmpty();
		assertThat(alertas(admin, "?cohortId=" + vacia.cohorte().id())).isEmpty();
	}

	/** Criterio 15. */
	@Test
	void un_umbral_apagado_no_abre_alertas() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		Map<String, Object> apagado = umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null);
		apagado.put("enabled", false);
		crear(admin, apagado).expectStatus().isCreated();

		assertThat(evaluar(admin)).isEmpty();
		assertThat(alertas(admin, "")).isEmpty();
	}

	/** Criterio 16. */
	@Test
	void el_administrador_cierra_una_alerta_a_mano_y_si_sigue_fuera_de_rango_la_proxima_evaluacion_abre_otra() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null)).expectStatus().isCreated();
		String alerta = (String) evaluar(admin).get(0).get("id");

		Instant antes = clock.instant();
		Map<String, Object> cerrada = body(post(admin, BASE + "/alerts/{id}/resolve", Map.of(), alerta)
				.expectStatus().isOk());
		assertThat(cerrada).containsEntry("id", alerta).containsEntry("status", "RESOLVED");
		assertThat(Instant.parse((String) cerrada.get("resolvedAt"))).isAfterOrEqualTo(antes.minusSeconds(1));
		// Cerrarla otra vez la deja como está.
		assertThat(body(post(admin, BASE + "/alerts/{id}/resolve", Map.of(), alerta).expectStatus().isOk()))
				.containsEntry("resolvedAt", cerrada.get("resolvedAt"));

		assertThat(evaluar(admin)).singleElement().satisfies(nueva -> assertThat(nueva)
				.containsEntry("status", "ACTIVE").doesNotContainEntry("id", alerta));
		assertThat(alertas(admin, "")).extracting(a -> a.get("status")).containsExactly("ACTIVE", "RESOLVED");
		problema(post(admin, BASE + "/alerts/{id}/resolve", Map.of(), UUID.randomUUID()), 404, "not-found");
	}

	/** Criterio 17. */
	@Test
	void el_docente_ve_solo_las_alertas_de_sus_cohortes_y_no_maneja_umbrales_ni_alertas() {
		TestOrganization escuela = organizations.create();
		Curso suya = curso(escuela, 1);
		Reportes.Cuenta otroDocente = reportes.cuenta(escuela, Role.PROFESSOR, "Otro");
		Reportes.Cohorte ajena = cohorteActiva(otroDocente.client());
		Reportes.Cuenta alumno = reportes.cuenta(escuela, Role.STUDENT, "DeLaAjena");
		validado(otroDocente.client(), alumno, ajena, "A-1");
		Reportes.Cuenta lector = reportes.cuenta(escuela, Role.PROFESSOR, "Lector");
		asignar(escuela.as(Role.PROFESSOR), suya.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		RestTestClient admin = escuela.as(Role.ADMIN);
		crear(admin, umbral("DROPOUT_RATE", null, null, 50, null)).expectStatus().isCreated();
		assertThat(evaluar(admin)).hasSize(2);

		RestTestClient docente = escuela.as(Role.PROFESSOR);
		assertThat(alertas(docente, "")).singleElement()
				.satisfies(a -> assertThat(a).containsEntry("cohortId", suya.cohorte().id().toString()));
		assertThat(alertas(lector.client(), "")).hasSize(1);
		assertThat(alertas(otroDocente.client(), "")).singleElement()
				.satisfies(a -> assertThat(a).containsEntry("cohortId", ajena.id().toString()));
		assertThat(alertas(admin, "")).hasSize(2);
		problema(get(docente, BASE + "/alerts?cohortId=" + ajena.id()), 403, "forbidden");
		assertThat(alertas(docente, "?cohortId=" + suya.cohorte().id())).hasSize(1);

		String alerta = (String) alertas(docente, "").get(0).get("id");
		problema(crear(docente, umbral("FAILURE_RATE", null, null, 50, null)), 403, "forbidden");
		problema(get(docente, BASE + "/alert-thresholds"), 403, "forbidden");
		problema(post(docente, BASE + "/alerts/evaluate", Map.of()), 403, "forbidden");
		problema(post(docente, BASE + "/alerts/{id}/resolve", Map.of(), alerta), 403, "forbidden");
		// El gestor y el alumno no ven alertas.
		problema(get(escuela.as(Role.GESTOR), BASE + "/alerts"), 403, "forbidden");
		problema(get(escuela.as(Role.STUDENT), BASE + "/alerts"), 403, "forbidden");
	}

	/** Criterio 18, con la evaluación que corre cada 15 minutos. */
	@Test
	void la_evaluacion_programada_deja_cada_alerta_en_su_organizacion() {
		Curso deA = curso(organizations.create(), 1);
		Curso deB = curso(organizations.create(), 1);
		RestTestClient adminA = deA.escuela().as(Role.ADMIN);
		RestTestClient adminB = deB.escuela().as(Role.ADMIN);
		crear(adminA, umbral("DROPOUT_RATE", null, null, 50, null)).expectStatus().isCreated();
		crear(adminB, umbral("DROPOUT_RATE", deB.cohorte().id(), null, 50, null)).expectStatus().isCreated();

		assertThat(evaluator.evaluateAll()).isGreaterThanOrEqualTo(2);

		List<Map<String, Object>> deLaA = alertas(adminA, "");
		List<Map<String, Object>> deLaB = alertas(adminB, "");
		assertThat(deLaA).singleElement().satisfies(a -> assertThat(a).containsEntry("cohortId", deA.cohorte().id().toString()));
		assertThat(deLaB).singleElement().satisfies(a -> assertThat(a).containsEntry("cohortId", deB.cohorte().id().toString()));
		assertThat(jdbc.queryForObject("select organization_id from reporting_alert where id = ?", UUID.class,
				UUID.fromString((String) deLaA.get(0).get("id")))).isEqualTo(deA.escuela().id());
		problema(post(adminB, BASE + "/alerts/{id}/resolve", Map.of(), deLaA.get(0).get("id")), 404, "not-found");
		problema(get(adminB, BASE + "/alerts?cohortId=" + deA.cohorte().id()), 404, "not-found");
		assertThat(alertas(adminA, "?status=ACTIVE")).hasSize(1);
	}

	@Test
	void cambiar_un_umbral_con_la_ventana_abierta_reinicia_la_cuenta_de_la_duracion() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, 30))
				.expectStatus().isCreated());
		assertThat(evaluar(admin)).isEmpty();
		pasan30Minutos(umbral);

		put(admin, BASE + "/alert-thresholds/{id}", umbral(null, null, null, 60, 30), umbral).expectStatus().isOk();
		assertThat(evaluar(admin)).isEmpty();
		pasan30Minutos(umbral);
		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> assertThat(alerta).containsEntry("status", "ACTIVE"));
	}

	@Test
	void un_umbral_que_se_apaga_mientras_la_evaluacion_espera_su_fila_no_abre_alerta() throws Exception {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null))
				.expectStatus().isCreated());

		// La evaluación ya leyó el umbral prendido; mientras espera su fila, otro lo apaga.
		List<Map<String, Object>> cambios = conOtraTransaccion(curso.escuela(), tomar(umbral), () -> {
			AlertThreshold tomado = thresholds.findForUpdateById(umbral).orElseThrow();
			tomado.update(tomado.settings(), false, clock.instant());
			thresholds.saveAndFlush(tomado);
		}, () -> evaluar(admin));

		assertThat(cambios).isEmpty();
		assertThat(alertas(admin, "")).isEmpty();
	}

	@Test
	void el_cierre_a_mano_espera_a_la_evaluacion_que_tiene_el_umbral() throws Exception {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null))
				.expectStatus().isCreated());
		UUID alerta = UUID.fromString((String) evaluar(admin).get(0).get("id"));

		// Una evaluación con el umbral tomado ve el indicador de vuelta en el rango y cierra la alerta.
		Map<String, Object> cerrada = conOtraTransaccion(curso.escuela(), tomar(umbral), () -> {
			Alert abierta = alerts.findById(alerta).orElseThrow();
			abierta.resolve(BigDecimal.ZERO, "Volvió al rango.", clock.instant());
			alerts.saveAndFlush(abierta);
		}, () -> body(post(admin, BASE + "/alerts/{id}/resolve", Map.of(), alerta).expectStatus().isOk()));

		assertThat(cerrada).containsEntry("status", "RESOLVED").containsEntry("details", "Volvió al rango.");
		assertThat(valor(cerrada)).isEqualByComparingTo("0");
	}

	@Test
	void cerrar_a_mano_borra_la_ventana_y_la_evaluacion_siguiente_vuelve_a_esperar() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, 30))
				.expectStatus().isCreated());
		assertThat(evaluar(admin)).isEmpty();
		pasan30Minutos(umbral);
		String alerta = (String) evaluar(admin).get(0).get("id");

		post(admin, BASE + "/alerts/{id}/resolve", Map.of(), alerta).expectStatus().isOk();
		assertThat(evaluar(admin)).isEmpty();
		assertThat(alertas(admin, "?status=ACTIVE")).isEmpty();
	}

	@Test
	void borrar_un_umbral_cierra_sus_alertas_abiertas() {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null))
				.expectStatus().isCreated());
		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> assertThat(alerta).containsEntry("status", "ACTIVE"));

		admin.delete().uri(BASE + "/alert-thresholds/{id}", umbral).exchange().expectStatus().isNoContent();
		assertThat(alertas(admin, "")).singleElement().satisfies(alerta -> {
			assertThat(alerta).containsEntry("status", "RESOLVED")
					.containsEntry("details", "Cerrada porque se borró el umbral.");
			assertThat(alerta.get("resolvedAt")).isNotNull();
		});
	}

	@Test
	void el_umbral_de_una_cohorte_archivada_se_sigue_evaluando_y_el_de_todas_no_la_mira() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Reportes.Cohorte cohorte = cohorteActiva(docente);
		UUID inscripcion = validado(docente, reportes.cuenta(escuela, Role.STUDENT, "Archivado"), cohorte, "A-1");
		put(docente, Reportes.COURSES + "/cohorts/{id}/final-statuses",
				Map.of("items", List.of(Map.of("enrollmentId", inscripcion, "status", "PROMOTED"))), cohorte.id())
				.expectStatus().isOk();
		post(docente, Reportes.COURSES + "/cohorts/{id}/archive", Map.of(), cohorte.id()).expectStatus().isOk();
		RestTestClient admin = escuela.as(Role.ADMIN);
		UUID deLaCohorte = id(crear(admin, umbral("DROPOUT_RATE", cohorte.id(), null, 50, null)).expectStatus()
				.isCreated());
		crear(admin, umbral("DROPOUT_RATE", null, null, 50, null)).expectStatus().isCreated();

		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> assertThat(alerta)
				.containsEntry("thresholdId", deLaCohorte.toString()).containsEntry("cohortId", cohorte.id().toString()));
	}

	@Test
	void la_evaluacion_que_espera_el_umbral_mide_despues_de_esperar() throws Exception {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, null))
				.expectStatus().isCreated());
		assertThat(evaluar(admin)).singleElement().satisfies(alerta -> assertThat(valor(alerta)).isEqualByComparingTo("100"));

		// Mientras la evaluación espera la fila, el único alumno hace un intento: el abandono baja a 0.
		List<Map<String, Object>> cambios = conOtraTransaccion(curso.escuela(), tomar(umbral),
				() -> resolvio(curso, curso.alumnos().get(0), 1, 0), () -> evaluar(admin));

		assertThat(cambios).singleElement().satisfies(alerta -> {
			assertThat(alerta).containsEntry("status", "RESOLVED");
			assertThat(valor(alerta)).isEqualByComparingTo("0");
		});
	}

	@Test
	void la_evaluacion_que_espera_el_umbral_toma_la_hora_despues_de_esperar() throws Exception {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID umbral = id(crear(admin, umbral("DROPOUT_RATE", curso.cohorte().id(), null, 50, 30))
				.expectStatus().isCreated());

		AtomicReference<Instant> soltada = new AtomicReference<>();
		assertThat(conOtraTransaccion(curso.escuela(), tomar(umbral), () -> soltada.set(clock.instant()),
				() -> evaluar(admin))).isEmpty();

		Instant desde = jdbc.queryForObject("select breach_since from reporting_alert_breach where threshold_id = ?",
				Timestamp.class, umbral).toInstant();
		assertThat(desde).isAfterOrEqualTo(soltada.get().truncatedTo(ChronoUnit.MICROS));
	}

	@Test
	void dos_umbrales_iguales_a_la_vez_el_segundo_es_409() throws Exception {
		Curso curso = curso(organizations.create(), 1);
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		UUID cohorte = curso.cohorte().id();

		// El primero entra y todavía no confirma: el segundo no lo ve y choca contra el índice único.
		Runnable primero = () -> thresholds.saveAndFlush(new AlertThreshold(
				new ThresholdSettings(Indicator.DROPOUT_RATE, null, BigDecimal.TEN, null), cohorte, true, clock.instant()));
		Integer segundo = conOtraTransaccion(curso.escuela(), primero, () -> { },
				() -> crear(admin, umbral("DROPOUT_RATE", cohorte, null, 50, null)).expectStatus().isEqualTo(409)
						.expectBody().jsonPath("$.detail")
						.isEqualTo("Ya hay un umbral de ese indicador para esa cohorte (o para todas): hay que cambiar ese.")
						.returnResult().getStatus().value());

		assertThat(segundo).isEqualTo(409);
		assertThat(list(get(admin, BASE + "/alert-thresholds").expectStatus().isOk())).singleElement()
				.satisfies(creado -> assertThat(new BigDecimal(creado.get("maxValue").toString()))
						.isEqualByComparingTo("10"));
	}

	/** Un solo punto para quién ve qué: sin {@code cohortId} se ve lo mismo que pidiendo cada cohorte. */
	@Test
	void sin_cohorte_un_gestor_con_permiso_de_alertas_ve_lo_mismo_que_cohorte_por_cohorte() {
		TestOrganization escuela = organizations.create();
		Curso comoGestor = curso(escuela, 1);
		Curso comoDocente = curso(escuela, 1);
		UUID gestor = escuela.user(Role.GESTOR).id();
		asignar(escuela.as(Role.PROFESSOR), comoGestor.cohorte(), gestor, "GESTOR");
		asignar(escuela.as(Role.PROFESSOR), comoDocente.cohorte(), gestor, "PROFESSOR");
		RestTestClient admin = escuela.as(Role.ADMIN);
		crear(admin, umbral("DROPOUT_RATE", null, null, 50, null)).expectStatus().isCreated();
		assertThat(evaluar(admin)).hasSize(2);

		// El rol GESTOR no tiene permiso de ver alertas: se le arma uno que sí, para probar la regla.
		AuthenticatedUser conAlertas = new AuthenticatedUser(gestor, escuela.id(), UUID.randomUUID(), "GESTOR",
				Set.of(ReportingPermissions.ALERTS_READ), false);
		Page<AlertView> todas = TenantScope.call(escuela.id(), () -> alertService.list(conAlertas, null, null, 0, 20));
		assertThat(todas.getContent()).singleElement()
				.satisfies(alerta -> assertThat(alerta.cohortId()).isEqualTo(comoGestor.cohorte().id()));
		assertThat(TenantScope.call(escuela.id(),
				() -> alertService.list(conAlertas, null, comoGestor.cohorte().id(), 0, 20)).getContent()).hasSize(1);
		assertThatThrownBy(() -> TenantScope.call(escuela.id(),
				() -> alertService.list(conAlertas, null, comoDocente.cohorte().id(), 0, 20)))
				.isInstanceOfSatisfying(ProblemException.class,
						problem -> assertThat(problem.type()).isEqualTo(ProblemType.FORBIDDEN));
	}

	@Test
	void la_evaluacion_queda_programada_cada_15_minutos() {
		assertThat(schedulers.stream().flatMap(holder -> holder.getScheduledTasks().stream())).anySatisfy(scheduled -> {
			assertThat(scheduled.getTask()).isInstanceOf(CronTask.class);
			assertThat(((CronTask) scheduled.getTask()).getExpression()).isEqualTo("0 */15 * * * *");
			assertThat(scheduled.toString()).contains("AlertEvaluationJob.evaluate");
		});
	}

	@Test
	void el_listado_pagina_y_rechaza_una_pagina_fuera_de_limites() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);

		Map<String, Object> pagina = body(get(admin, BASE + "/alerts?page=0&size=100").expectStatus().isOk());
		assertThat(pagina).containsEntry("page", 0).containsEntry("size", 100).containsEntry("totalItems", 0);
		problema(get(admin, BASE + "/alerts?size=101"), 400, "validation-error");
		problema(get(admin, BASE + "/alerts?page=21474837&size=100"), 400, "validation-error");
		problema(get(admin, BASE + "/alerts?status=OTRO"), 400, "validation-error");
	}
}
