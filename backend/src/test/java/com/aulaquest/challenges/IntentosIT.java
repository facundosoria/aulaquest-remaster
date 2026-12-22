package com.aulaquest.challenges;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;

import static com.aulaquest.challenges.Correccion.practicoPublicado;
import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Abrir, retomar y entregar (criterios 7, 8, 10, 11, 12 y 14), y el intento en corrección (criterio 33 de
 * {@code practical}): entregar con la nota pendiente, el aviso del contenido y {@code lockOpen}.
 */
@IntegrationTest
class IntentosIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final DesafiosIT.Contenido contenido;
	private final DesafiosIT.Oyente oyente;
	private final JdbcTemplate jdbc;
	private final ContenidoPractico practico;
	private final Correccion correccion;

	@Autowired
	IntentosIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			DesafiosIT.Contenido contenido, DesafiosIT.Oyente oyente, JdbcTemplate jdbc, ContenidoPractico practico,
			AttemptCompletion completion, AttemptLocks locks, AttemptDirectory directory,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.contenido = contenido;
		this.oyente = oyente;
		this.jdbc = jdbc;
		this.practico = practico;
		this.correccion = new Correccion(completion, locks, directory, transactions, jdbc);
	}

	/** Criterio 7. */
	@Test
	void abrir_da_el_intento_1_y_abrir_otra_vez_el_mismo() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30));

		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Map<String, Object> otraVez = body(abrir(curso.alumno(), desafio).expectStatus().isOk());

		assertThat(abierto).containsEntry("number", 1).containsEntry("status", "OPEN").containsEntry("lifeAtStake", false)
				.containsEntry("score", null).containsEntry("challengeId", desafio.toString());
		assertThat(abierto.get("expiresAt")).isNotNull();
		assertThat(otraVez.get("id")).isEqualTo(abierto.get("id"));
		assertThat(contenido.programar(desafio).preparados()).hasSize(1);
		assertThat(list(get(curso.alumno(), BASE + "/challenges/{id}/attempts/me", desafio).expectStatus().isOk()))
				.extracting(a -> a.get("id")).containsExactly(abierto.get("id"));
		assertThat(oyente.resultados(desafio, curso.alumnoId())).hasSize(1)
				.allSatisfy(e -> assertThat(e.previousStatus()).isNull());
	}

	/** Criterio 8: quién no cursa recibe 403; un desafío que no está abierto, 409. */
	@Test
	void abre_solo_el_alumno_que_cursa_un_desafio_publicado_y_sin_vencer() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of());

		Desafios.Cuenta pendiente = desafios.cuenta(escuela, Role.STUDENT, "Pendiente");
		Desafios.inscribir(pendiente.client(), curso.cohorte(), "P-1");
		problema(abrir(pendiente.client(), desafio), 403, "forbidden");

		Desafios.Cuenta deOtra = desafios.cuenta(escuela, Role.STUDENT, "Otra");
		Desafios.Cohorte otraCohorte = Desafios.cohorteActiva(curso.docente());
		Desafios.validado(curso.docente(), deOtra.client(), otraCohorte, "O-1");
		problema(abrir(deOtra.client(), desafio), 403, "forbidden");

		Desafios.Cuenta retirado = desafios.cuenta(escuela, Role.STUDENT, "Retirado");
		UUID inscripcion = Desafios.validado(curso.docente(), retirado.client(), curso.cohorte(), "R-1");
		Desafios.retirar(curso.docente(), inscripcion);
		problema(abrir(retirado.client(), desafio), 403, "forbidden");
		problema(abrir(curso.docente(), desafio), 403, "forbidden");

		UUID borrador = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of());
		contenido.programar(borrador);
		problema(abrir(curso.alumno(), borrador), 409, "challenge-not-open");

		UUID archivado = publicado(curso, contenido, Map.of());
		Desafios.archivar(curso.docente(), archivado).expectStatus().isOk();
		problema(abrir(curso.alumno(), archivado), 409, "challenge-not-open");

		UUID vencido = publicado(curso, contenido, Map.of("dueAt", Instant.now().plus(1, ChronoUnit.DAYS).toString()));
		jdbc.update("UPDATE challenges_challenge SET due_at = now() - interval '1 minute' WHERE id = ?", vencido);
		problema(abrir(curso.alumno(), vencido), 409, "challenge-not-open");

		Desafios.Curso archivada = Desafios.curso(organizations.create());
		UUID deArchivada = publicado(archivada, contenido, Map.of());
		Desafios.archivarCohorte(archivada.docente(), archivada.cohorte(), archivada.inscripcion()).expectStatus().isOk();
		problema(abrir(archivada.alumno(), deArchivada), 409, "challenge-not-open");

		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE cohort_id IN (?, ?)", Integer.class,
				curso.cohorte().id(), archivada.cohorte().id())).isZero();
	}

	/** Criterio 10: con retries 1, el 1 y el 2 gratis; el 3 pone una vida en juego mientras está abierto. */
	@Test
	void con_un_reintento_el_tercer_intento_pone_una_vida_en_juego() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("retries", 1), 10, 10, 10);

		assertThat(intentar(curso.alumno(), desafio)).containsEntry("lifeAtStake", false).containsEntry("passed", false);
		assertThat(body(get(curso.alumno(), BASE + "/challenges/{id}", desafio))).containsEntry("freeAttemptsLeft", 1);
		assertThat(intentar(curso.alumno(), desafio)).containsEntry("lifeAtStake", false);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);

		Map<String, Object> tercero = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(tercero).containsEntry("number", 3).containsEntry("lifeAtStake", true);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 1);
		assertThat(body(Desafios.cuentaPropia(curso.alumno(), curso.cohorte().id()))).containsEntry("reservedLives", 1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 11: sin vidas disponibles, 409 no-lives-left y no queda intento. */
	@Test
	void sin_vidas_disponibles_no_se_abre_y_no_queda_intento() {
		TestOrganization escuela = organizations.create();
		Desafios.parametro(escuela, "PAR-12", Map.of("initial_lives", 1, "max_lives", 1));
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 0, 0, 0);

		intentar(curso.alumno(), desafio);
		assertThat(intentar(curso.alumno(), desafio)).containsEntry("lifeAtStake", true).containsEntry("lifeLost", true);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 0);

		problema(abrir(curso.alumno(), desafio), 409, "no-lives-left");
		assertThat(list(get(curso.alumno(), BASE + "/challenges/{id}/attempts/me", desafio))).hasSize(2);
		// El contenido sí preparó el tercero, pero en la transacción que se deshizo: en la base no hay nada.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ?", Integer.class,
				desafio)).isEqualTo(2);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 12: la nota es la del contenido; con la nota igual al umbral, aprueba. */
	@Test
	void entregar_da_la_nota_del_contenido_y_el_umbral_aprueba() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("approvalThreshold", 60, "retries", 1), 59.99, 60);

		Map<String, Object> primero = intentar(curso.alumno(), desafio);
		assertThat(primero).containsEntry("status", "GRADED").containsEntry("closedBy", "STUDENT")
				.containsEntry("score", 59.99).containsEntry("passed", false);
		Map<String, Object> segundo = intentar(curso.alumno(), desafio);
		assertThat(segundo).containsEntry("score", 60.0).containsEntry("passed", true);
		assertThat(segundo.get("closedAt")).isNotNull();
		assertThat(oyente.corregidos(UUID.fromString((String) segundo.get("id")))).singleElement()
				.satisfies(e -> assertThat(e.passed()).isTrue());
	}

	/** Criterio 14: el intento de otro alumno no existe. */
	@Test
	void el_intento_de_otro_alumno_no_existe() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of());
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Desafios.Cuenta otro = desafios.cuenta(escuela, Role.STUDENT, "Vecino");
		Desafios.validado(curso.docente(), otro.client(), curso.cohorte(), "V-1");

		problema(get(otro.client(), BASE + "/attempts/{id}", intento), 404, "not-found");
		problema(entregar(otro.client(), intento), 404, "not-found");
		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).containsEntry("status", "OPEN");
		// El docente con papel lo ve.
		assertThat(body(get(curso.docente(), BASE + "/attempts/{id}", intento).expectStatus().isOk()))
				.containsEntry("status", "OPEN");
		assertThat(List.of(intento)).isNotEmpty();
	}

	/**
	 * Criterio 33 de {@code practical}: un desafío práctico se configura como un teórico; si al entregar la nota
	 * todavía no está, el intento sigue abierto en corrección y nada se liquida (la vida sigue en juego).
	 */
	@Test
	void entregar_con_la_nota_pendiente_deja_el_intento_abierto_en_correccion() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = practicoPublicado(curso, practico, Map.of("timeLimitMinutes", 30), 0, 90);
		assertThat(body(get(curso.docente(), BASE + "/challenges/{id}", desafio))).containsEntry("kind", "PRACTICAL")
				.containsEntry("status", "PUBLISHED");
		// El primero se corrige en el momento, como siempre, y desaprueba: el segundo pone una vida en juego.
		Map<String, Object> primero = intentar(curso.alumno(), desafio);
		assertThat(primero).containsEntry("status", "GRADED").containsEntry("gradingPending", false);
		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(abierto).containsEntry("lifeAtStake", true).containsEntry("gradingPending", false);
		UUID intento = UUID.fromString((String) abierto.get("id"));

		practico.programar(desafio).notaPendiente();
		Map<String, Object> entregado = body(entregar(curso.alumno(), intento).expectStatus().isOk());

		assertThat(entregado).containsEntry("status", "OPEN").containsEntry("gradingPending", true)
				.containsEntry("closedAt", null).containsEntry("closedBy", null).containsEntry("score", null)
				.containsEntry("passed", null).containsEntry("coinsAwarded", null).containsEntry("lifeLost", null);
		assertThat(correccion.fila(intento)).containsEntry("status", "OPEN").containsEntry("closed_by", null)
				.containsEntry("grading_requested_by", "STUDENT").containsEntry("pedida", true);
		assertThat(practico.programar(desafio).arranques()).extracting(a -> a.by())
				.containsExactly(ClosedBy.STUDENT, ClosedBy.STUDENT);
		// Nada se liquidó: ni nota pedida, ni evento, ni asiento, y la vida sigue reservada.
		assertThat(practico.programar(desafio).corregidos()).isEqualTo(1);
		assertThat(oyente.corregidos(intento)).isEmpty();
		assertThat(correccion.asientosDeVida(intento)).isZero();
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 1);
		// Sigue siendo el intento abierto del alumno: abrir devuelve ese mismo, y todos lo ven en corrección.
		assertThat(body(abrir(curso.alumno(), desafio).expectStatus().isOk())).containsEntry("id", intento.toString())
				.containsEntry("gradingPending", true);
		assertThat(list(get(curso.alumno(), BASE + "/challenges/{id}/attempts/me", desafio)).getFirst())
				.containsEntry("id", intento.toString()).containsEntry("gradingPending", true);
		assertThat(body(get(curso.docente(), BASE + "/attempts/{id}", intento).expectStatus().isOk()))
				.containsEntry("status", "OPEN").containsEntry("gradingPending", true);
		assertThat(correccion.ver(escuela.id(), intento)).satisfies(vista -> {
			assertThat(vista.status()).isEqualTo(AttemptStatus.OPEN);
			assertThat(vista.gradingPending()).isTrue();
		});
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 33: el aviso del contenido lo cierra como lo hubiera cerrado la entrega, con la nota y las recompensas. */
	@Test
	void complete_cierra_el_intento_en_correccion_con_la_nota_y_las_recompensas() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = practicoPublicado(curso, practico, Map.of("timeLimitMinutes", 30), 80);
		practico.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();
		// Llega la nota después de su hora: se cierra igual, y lo cerró el alumno.
		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 minute' WHERE id = ?", intento);

		correccion.completar(escuela.id(), intento);

		Map<String, Object> cerrado = body(get(curso.alumno(), BASE + "/attempts/{id}", intento).expectStatus().isOk());
		assertThat(cerrado).containsEntry("status", "GRADED").containsEntry("gradingPending", false)
				.containsEntry("closedBy", "STUDENT").containsEntry("score", 80.0).containsEntry("passed", true)
				.containsEntry("coinsAwarded", 50).containsEntry("lifeLost", false);
		assertThat(cerrado.get("closedAt")).isNotNull();
		assertThat(correccion.fila(intento)).containsEntry("status", "GRADED").containsEntry("closed_by", "STUDENT")
				.containsEntry("grading_requested_by", null).containsEntry("pedida", false);
		assertThat(correccion.ver(escuela.id(), intento).gradingPending()).isFalse();
		assertThat(oyente.corregidos(intento)).singleElement().satisfies(e -> {
			assertThat(e.challengeKind()).isEqualTo(ChallengeKind.PRACTICAL);
			assertThat(e.closedBy()).isEqualTo(ClosedBy.STUDENT);
			assertThat(e.score()).isEqualByComparingTo("80");
			assertThat(e.coinsAwarded()).isEqualTo(50);
		});
		assertThat(oyente.resultados(desafio, curso.alumnoId())).last()
				.satisfies(e -> assertThat(e.status().name()).isEqualTo("PASSED"));
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString()).isEqualTo("50.00");
		// complete no vuelve a preguntar si la nota está: la pide.
		assertThat(practico.programar(desafio).arranques()).hasSize(1);
		assertThat(practico.programar(desafio).corregidos()).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 33: el mismo aviso dos veces liquida una sola vez. */
	@Test
	void complete_dos_veces_deja_un_solo_asiento() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();

		// El primero, dentro de una transacción de quien llama que se deshace: complete abre la suya y queda confirmado.
		correccion.completarEnUnaTransaccionQueSeDeshace(escuela.id(), intento);
		Map<String, Object> cerrado = body(get(curso.alumno(), BASE + "/attempts/{id}", intento));
		assertThat(cerrado).containsEntry("status", "GRADED");
		correccion.completar(escuela.id(), intento);

		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).isEqualTo(cerrado)
				.containsEntry("status", "GRADED").containsEntry("coinsAwarded", 50);
		assertThat(correccion.asientosDeMonedas(intento)).isEqualTo(1);
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(1);
		assertThat(oyente.corregidos(intento)).hasSize(1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString()).isEqualTo("50.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Criterio 33: en un intento en corrección ya no se escribe. {@code lockOpen} responde {@code attempt-closed}
	 * antes de su hora y también después, con el intento todavía {@code OPEN}.
	 */
	@Test
	void lockOpen_de_un_intento_en_correccion_da_attempt_closed_antes_y_despues_de_su_hora() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(correccion.bloquearAbierto(escuela.id(), intento, curso.alumnoId()).attemptId()).isEqualTo(intento);

		entregar(curso.alumno(), intento).expectStatus().isOk();
		assertThatThrownBy(() -> correccion.bloquearAbierto(escuela.id(), intento, curso.alumnoId()))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.ATTEMPT_CLOSED));

		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 minute' WHERE id = ?", intento);
		assertThatThrownBy(() -> correccion.bloquearAbierto(escuela.id(), intento, curso.alumnoId()))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.ATTEMPT_CLOSED));
		assertThat(correccion.fila(intento)).containsEntry("status", "OPEN").containsEntry("pedida", true);
	}
}
