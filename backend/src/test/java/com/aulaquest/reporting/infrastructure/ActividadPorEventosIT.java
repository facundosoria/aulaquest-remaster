package com.aulaquest.reporting.infrastructure;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.challenges.spi.event.AttemptGraded;
import com.aulaquest.economy.spi.event.LivesExhausted;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.application.ActivityRecorder;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Criterios 20 a 24: lo que el alumno hace en {@code challenges} y en {@code economy} llega solo a su
 * actividad. Los hechos son los de verdad (abre y entrega por la API); a mano solo se repiten eventos.
 */
@IntegrationTest
class ActividadPorEventosIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final ActivityRecorder recorder;
	private final ActivityEvents listener;
	private final ApplicationEventPublisher events;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	private AttemptCompletion completion;

	@Autowired
	private DesafiosIT.Oyente oyente;

	@Autowired
	ActividadPorEventosIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, ActivityRecorder recorder,
			ActivityEvents listener, ApplicationEventPublisher events, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.recorder = recorder;
		this.listener = listener;
		this.events = events;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterios 20 y 21. */
	@Test
	void abrir_y_entregar_llegan_al_panel_y_un_desaprobado_que_aprueba_no_cuenta_dos_veces() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 10, 90);
		UUID otro = publicado(curso, contenido, Map.of());

		abrir(curso.alumno(), otro).expectStatus().isCreated();
		assertThat(actividad(curso)).as("abrir ya es actividad").containsEntry("attempts", 0)
				.containsEntry("challenges_passed", 0).containsEntry("challenges_failed", 0);

		intentar(curso.alumno(), desafio);
		assertThat(actividad(curso)).containsEntry("attempts", 1).containsEntry("challenges_passed", 0)
				.containsEntry("challenges_failed", 1);
		intentar(curso.alumno(), desafio);
		assertThat(actividad(curso)).containsEntry("attempts", 2).containsEntry("challenges_passed", 1)
				.containsEntry("challenges_failed", 0);

		Map<?, ?> panel = curso.docente().get().uri("/api/v1/reporting/cohorts/{id}/panel", curso.cohorte().id())
				.exchange().expectStatus().isOk().expectBody(Map.class).returnResult().getResponseBody();
		assertThat((List<?>) panel.get("students")).singleElement().satisfies(row -> {
			Map<?, ?> alumno = (Map<?, ?>) row;
			assertThat(alumno.get("attempts")).isEqualTo(2);
			assertThat(alumno.get("lastActivityAt")).isNotNull();
		});
	}

	/** En una fila que ya existe, el cambio de resultado mueve la última actividad. */
	@Test
	void abrir_un_segundo_desafio_mueve_la_ultima_actividad() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		abrir(curso.alumno(), publicado(curso, contenido, Map.of())).expectStatus().isCreated();
		jdbc.update("UPDATE reporting_student_activity SET last_activity_at = now() - interval '20 days' WHERE cohort_id = ?",
				curso.cohorte().id());

		abrir(curso.alumno(), publicado(curso, contenido, Map.of())).expectStatus().isCreated();

		assertThat(jdbc.queryForObject("""
				SELECT last_activity_at > now() - interval '1 day' FROM reporting_student_activity
				WHERE cohort_id = ?""", Boolean.class, curso.cohorte().id())).isTrue();
	}

	/** Criterio 25: cuenta el intento y el desaprobado, y la última actividad queda en la apertura. */
	@Test
	void un_intento_vencido_cuenta_pero_la_ultima_actividad_queda_en_la_apertura() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1), 10);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Object apertura = actividad(curso).get("last_activity_at");

		vencer(curso, intento);

		assertThat(actividad(curso)).containsEntry("attempts", 1).containsEntry("challenges_failed", 1)
				.containsEntry("last_activity_at", apertura);
	}

	/** Criterio 25, con la última vida: agotarlas por vencimiento tampoco es actividad; entregar, sí. */
	@Test
	void quedarse_sin_vidas_por_vencimiento_no_mueve_la_ultima_actividad() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1), 10, 10, 10, 10);
		intentar(curso.alumno(), desafio);
		intentar(curso.alumno(), desafio);
		jdbc.update("UPDATE reporting_student_activity SET last_activity_at = now() - interval '20 days' WHERE cohort_id = ?",
				curso.cohorte().id());
		intentar(curso.alumno(), desafio);
		Object entrega = actividad(curso).get("last_activity_at");
		assertThat(jdbc.queryForObject("""
				SELECT last_activity_at > now() - interval '1 day' FROM reporting_student_activity
				WHERE cohort_id = ?""", Boolean.class, curso.cohorte().id())).as("entregar es actividad").isTrue();

		vencer(curso, id(abrir(curso.alumno(), desafio).expectStatus().isCreated()));

		assertThat(actividad(curso)).containsEntry("attempts", 4).containsEntry("lives_exhausted", 1)
				.containsEntry("last_activity_at", entrega);
	}

	/** theoretical-correccion, criterio 17: entregó el día 1 y se corrige el día 5. */
	@Test
	void la_ultima_actividad_es_la_hora_de_la_entrega_y_no_la_de_la_correccion() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		ultimaActividad(curso, hace(10));
		entregar(curso.alumno(), intento).expectStatus().isOk();
		Instant entrega = hace(4);
		entregado(intento, entrega);

		corregir(curso, intento);

		assertThat(actividad(curso)).containsEntry("attempts", 1)
				.containsEntry("last_activity_at", Timestamp.from(entrega));
		assertThat(oyente.corregidos(intento)).singleElement().satisfies(e -> {
			assertThat(e.studentActedAt()).isEqualTo(entrega);
			assertThat(e.occurredAt()).isAfter(entrega.plus(Duration.ofDays(3)));
		});
	}

	/**
	 * Criterio 17: lo que hizo el día 3 queda; el aviso de la entrega del día 1 llega después y no la hace
	 * retroceder. Acá lo cierra una segunda entrega, con la nota ya lista: vale la hora de la primera.
	 */
	@Test
	void la_correccion_no_hace_retroceder_lo_que_hizo_despues_de_entregar() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();
		Instant entrega = hace(4);
		entregado(intento, entrega);
		Instant despues = hace(2);
		ultimaActividad(curso, despues);
		contenido.programar(desafio).notaLista();

		entregar(curso.alumno(), intento).expectStatus().isOk();

		assertThat(actividad(curso)).containsEntry("attempts", 1)
				.containsEntry("last_activity_at", Timestamp.from(despues));
		assertThat(oyente.corregidos(intento)).singleElement()
				.satisfies(e -> assertThat(e.studentActedAt()).isEqualTo(entrega));
	}

	/** Criterio 17: el que cerró el vencimiento tampoco la mueve cuando se corrige después. */
	@Test
	void un_intento_vencido_que_esperaba_correccion_no_mueve_la_ultima_actividad() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Instant apertura = hace(10);
		ultimaActividad(curso, apertura);
		jdbc.update("""
				UPDATE challenges_attempt SET opened_at = now() - interval '2 minutes',
				expires_at = now() - interval '1 minute' WHERE id = ?""", intento);
		entregar(curso.alumno(), intento).expectStatus().isOk();
		entregado(intento, hace(4));

		corregir(curso, intento);

		assertThat(actividad(curso)).containsEntry("attempts", 1)
				.containsEntry("last_activity_at", Timestamp.from(apertura));
		assertThat(oyente.corregidos(intento)).singleElement()
				.satisfies(e -> assertThat(e.closedBy()).isEqualTo(ClosedBy.EXPIRY));
	}

	/** challenges-notas, criterio 21: el panel refleja intentos y resultados después de corregir o anular. */
	@Test
	void anular_y_corregir_llegan_al_panel_y_el_evento_repetido_no_cambia_nada() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 10, 20);
		intentar(curso.alumno(), desafio);
		UUID segundo = UUID.fromString((String) intentar(curso.alumno(), desafio).get("id"));
		Instant antes = hace(20);
		ultimaActividad(curso, antes);

		// Anular un desaprobado no cambia el resultado: solo AttemptCorrected avisa que hay un intento menos.
		cambiar(curso, segundo, "annulment", Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", "x"));

		assertThat(actividad(curso)).containsEntry("attempts", 1).containsEntry("challenges_failed", 1)
				.containsEntry("last_activity_at", Timestamp.from(antes));

		jdbc.update("UPDATE reporting_student_activity SET attempts = 9 WHERE cohort_id = ?", curso.cohorte().id());
		AttemptCorrected repetido = new AttemptCorrected(curso.escuela().id(), segundo, UUID.randomUUID(),
				curso.cohorte().id(), desafio, curso.alumnoId(), true, Instant.now());
		publicar(curso.escuela(), repetido);
		publicar(curso.escuela(), repetido);

		assertThat(actividad(curso)).containsEntry("attempts", 1).containsEntry("challenges_failed", 1)
				.containsEntry("last_activity_at", Timestamp.from(antes));
		// Uno que no se puede guardar no le lanza a quien publicó.
		listener.on(new AttemptCorrected(curso.escuela().id(), segundo, UUID.randomUUID(), curso.cohorte().id(), desafio,
				null, true, Instant.now()));
	}

	private void cambiar(Desafios.Curso curso, UUID intento, String que, Map<String, Object> pedido) {
		Desafios.post(curso.docente(), Desafios.BASE + "/attempts/{id}/" + que, pedido, intento).expectStatus().isOk();
	}

	/** Un aviso de cambio de resultado que se perdió se repone con el del siguiente intento corregido. */
	@Test
	void un_intento_corregido_tambien_vuelve_a_preguntar_aprobados_y_fallados() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of());
		UUID intento = UUID.fromString((String) intentar(curso.alumno(), desafio).get("id"));
		Map<String, Object> antes = actividad(curso);

		for (ClosedBy quien : List.of(ClosedBy.STUDENT, ClosedBy.EXPIRY)) {
			jdbc.update("UPDATE reporting_student_activity SET challenges_passed = 7, challenges_failed = 7 WHERE cohort_id = ?",
					curso.cohorte().id());
			jdbc.update("DELETE FROM reporting_counted_fact WHERE reference_id = ?", intento);

			publicar(curso.escuela(), new AttemptGraded(curso.escuela().id(), curso.cohorte().id(), desafio, intento,
					curso.alumnoId(), 1, ChallengeKind.THEORETICAL, BigDecimal.TEN, false, quien, 0, 0, false,
					AttemptKind.NORMAL, false, Instant.now()));

			assertThat(actividad(curso)).containsEntry("challenges_passed", antes.get("challenges_passed"))
					.containsEntry("challenges_failed", antes.get("challenges_failed"));
		}
	}

	@Test
	void un_intento_de_recuperacion_tambien_cuenta_como_intento() {
		Desafios.Curso curso = Desafios.curso(organizations.create());

		UUID desafio = publicado(curso, contenido, Map.of(), 90);
		UUID intento = UUID.fromString((String) intentar(curso.alumno(), desafio).get("id"));
		jdbc.update("""
				UPDATE challenges_attempt SET kind = 'RECOVERY', life_at_stake = false, reward_coins = 0, reward_xp_max = 0,
				coins_awarded = 0, xp_awarded = 0 WHERE id = ?""", intento);
		jdbc.update("DELETE FROM reporting_counted_fact WHERE reference_id = ?", intento);
		jdbc.update("DELETE FROM reporting_student_activity WHERE cohort_id = ?", curso.cohorte().id());

		publicar(curso.escuela(), corregido(curso, desafio, intento, curso.alumnoId(), AttemptKind.RECOVERY));

		assertThat(actividad(curso)).containsEntry("attempts", 1);
	}

	/** Criterios 22 y 23: se pierden las tres vidas; los dos eventos repetidos no suman. */
	@Test
	void quedarse_sin_vidas_se_cuenta_una_vez_y_los_eventos_repetidos_no_suman() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 10, 10, 10, 10);
		List<Map<String, Object>> intentos = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			intentos.add(intentar(curso.alumno(), desafio));
		}
		assertThat(actividad(curso)).containsEntry("attempts", 4).containsEntry("lives_exhausted", 1)
				.containsEntry("challenges_failed", 1);
		UUID asiento = jdbc.queryForObject("""
				SELECT e.id FROM economy_life_entry e JOIN economy_account a ON a.id = e.account_id
				WHERE a.cohort_id = ? AND a.student_id = ? AND e.lives_after = 0""", UUID.class, curso.cohorte().id(),
				curso.alumnoId());

		AttemptGraded corregido = corregido(curso, desafio, UUID.fromString((String) intentos.getFirst().get("id")),
				curso.alumnoId());
		LivesExhausted agotadas = new LivesExhausted(curso.escuela().id(), curso.cohorte().id(), curso.alumnoId(),
				asiento, Instant.now());
		publicar(curso.escuela(), corregido);
		publicar(curso.escuela(), agotadas);

		assertThat(actividad(curso)).containsEntry("attempts", 4).containsEntry("lives_exhausted", 1);
	}

	/** Criterio 23, a la vez: cinco entregas del mismo intento de un alumno sin fila todavía. */
	@Test
	void el_mismo_intento_entregado_cinco_veces_a_la_vez_suma_uno() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		TestOrganization escuela = curso.escuela();
		UUID cohorte = curso.cohorte().id();
		UUID alumno = curso.alumnoId();
		UUID intento = UUID.fromString((String) intentar(curso.alumno(), publicado(curso, contenido, Map.of())).get("id"));
		jdbc.update("DELETE FROM reporting_counted_fact WHERE reference_id = ?", intento);
		jdbc.update("DELETE FROM reporting_student_activity WHERE cohort_id = ?", cohorte);

		ExecutorService pool = Executors.newFixedThreadPool(5);
		try {
			List<Future<?>> todos = new ArrayList<>();
			for (int i = 0; i < 5; i++) {
				todos.add(pool.submit(() -> TenantScope.run(escuela.id(),
						() -> recorder.attempted(cohorte, alumno, intento, Instant.now()))));
			}
			for (Future<?> uno : todos) {
				uno.get(20, TimeUnit.SECONDS);
			}
		} finally {
			pool.shutdownNow();
		}

		assertThat(jdbc.queryForObject("SELECT attempts FROM reporting_student_activity WHERE cohort_id = ?",
				Integer.class, cohorte)).isEqualTo(1);
	}

	/** Los resultados se preguntan con la fila ya bloqueada: lo que cambió mientras esperaba, se ve. */
	@Test
	void los_resultados_se_leen_despues_de_esperar_la_fila() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 10));
		ExecutorService hilo = Executors.newSingleThreadExecutor();
		try {
			Future<?> espera = transaction.execute(tx -> {
				jdbc.queryForList("SELECT id FROM reporting_student_activity WHERE cohort_id = ? FOR UPDATE",
						curso.cohorte().id());
				Future<?> llamada = hilo.submit(() -> TenantScope.run(curso.escuela().id(),
						() -> recorder.resultsChanged(curso.cohorte().id(), curso.alumnoId(), Instant.now())));
				assertThatThrownBy(() -> llamada.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
				jdbc.update("UPDATE challenges_result SET status = 'PASSED', first_passed_at = now() WHERE cohort_id = ?", curso.cohorte().id());
				return llamada;
			});
			espera.get(10, TimeUnit.SECONDS);
		} finally {
			hilo.shutdownNow();
		}

		assertThat(actividad(curso)).containsEntry("challenges_passed", 1).containsEntry("challenges_failed", 0);
	}

	/** Criterio 24: la misma referencia con otro alumno es 409 en el servicio y el oyente no la deja salir. */
	@Test
	void un_hecho_que_no_se_puede_guardar_no_le_lanza_a_quien_publico() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of());
		UUID intento = UUID.fromString((String) intentar(curso.alumno(), desafio).get("id"));
		AttemptGraded deOtro = corregido(curso, desafio, intento, curso.escuela().user(Role.ADMIN).id());

		assertThatThrownBy(() -> TenantScope.run(curso.escuela().id(), () -> recorder
				.attempted(curso.cohorte().id(), deOtro.studentId(), intento, Instant.now())))
				.hasMessageContaining("otro alumno");
		listener.on(deOtro);

		assertThat(jdbc.queryForObject("SELECT count(*) FROM reporting_student_activity WHERE cohort_id = ?",
				Integer.class, curso.cohorte().id())).isEqualTo(1);
		assertThat(actividad(curso)).containsEntry("attempts", 1);
	}

	private static Instant hace(int dias) {
		return Instant.now().minus(Duration.ofDays(dias)).truncatedTo(ChronoUnit.MICROS);
	}

	private void ultimaActividad(Desafios.Curso curso, Instant cuando) {
		jdbc.update("UPDATE reporting_student_activity SET last_activity_at = ? WHERE cohort_id = ?",
				Timestamp.from(cuando), curso.cohorte().id());
	}

	/** Corre hacia atrás la hora en que quedó esperando la corrección. */
	private void entregado(UUID intento, Instant cuando) {
		jdbc.update("UPDATE challenges_attempt SET grading_requested_at = ? WHERE id = ?", Timestamp.from(cuando),
				intento);
	}

	/** El aviso del contenido de que la nota está. */
	private void corregir(Desafios.Curso curso, UUID intento) {
		TenantScope.run(curso.escuela().id(), () -> completion.complete(intento));
	}

	/** El intento ya venció: entregarlo lo cierra el vencimiento, no el alumno. */
	private void vencer(Desafios.Curso curso, UUID intento) {
		jdbc.update("""
				UPDATE challenges_attempt SET opened_at = now() - interval '2 minutes',
				expires_at = now() - interval '1 minute' WHERE id = ?""", intento);
		assertThat(Desafios.body(entregar(curso.alumno(), intento).expectStatus().isOk()))
				.containsEntry("closedBy", "EXPIRY");
	}

	private Map<String, Object> actividad(Desafios.Curso curso) {
		return jdbc.queryForMap("SELECT * FROM reporting_student_activity WHERE cohort_id = ? AND account_id = ?",
				curso.cohorte().id(), curso.alumnoId());
	}

	private static AttemptGraded corregido(Desafios.Curso curso, UUID desafio, UUID intento, UUID alumno) {
		return corregido(curso, desafio, intento, alumno, AttemptKind.NORMAL);
	}

	private static AttemptGraded corregido(Desafios.Curso curso, UUID desafio, UUID intento, UUID alumno,
			AttemptKind tipo) {
		return new AttemptGraded(curso.escuela().id(), curso.cohorte().id(), desafio, intento, alumno, 1,
				ChallengeKind.THEORETICAL, BigDecimal.TEN, false, ClosedBy.STUDENT, 0, 0, false, tipo, false,
				Instant.now());
	}

	private void publicar(TestOrganization escuela, Object evento) {
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> events.publishEvent(evento)));
	}
}
