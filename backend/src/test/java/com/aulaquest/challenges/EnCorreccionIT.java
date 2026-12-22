package com.aulaquest.challenges;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.OpeningDecision;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El intento en corrección ({@code practical/T1}) contra lo demás que le puede pasar: otra entrega del alumno, su
 * retiro, el archivo del desafío y de la cohorte, un intento de recuperación y un aviso que no corresponde. Lo
 * básico (entregar con la nota pendiente, el aviso, {@code lockOpen}) está en {@code IntentosIT}; el vencimiento, en
 * {@code VencimientoIT}; las carreras, en {@code EnCorreccionConcurrenteIT}.
 */
@IntegrationTest
class EnCorreccionIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final DesafiosIT.Oyente oyente;
	private final CondicionAperturaIT.Condicion condicion;
	private final Correccion correccion;
	private final AttemptExpirySweep sweep;
	private final JdbcTemplate jdbc;
	private final List<UUID> conCondicion = new CopyOnWriteArrayList<>();

	@Autowired
	EnCorreccionIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, DesafiosIT.Oyente oyente,
			CondicionAperturaIT.Condicion condicion, AttemptCompletion completion, AttemptLocks locks,
			AttemptDirectory directory, AttemptExpirySweep sweep, PlatformTransactionManager transactions,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.oyente = oyente;
		this.condicion = condicion;
		this.correccion = new Correccion(completion, locks, directory, transactions, jdbc);
		this.sweep = sweep;
		this.jdbc = jdbc;
	}

	/** La condición de apertura la comparten todos los IT del contexto: vuelve a dejar abrir todo. */
	@AfterEach
	void olvidar() {
		conCondicion.forEach(condicion::olvidar);
	}

	/**
	 * Otra entrega con la nota todavía pendiente: el contenido vuelve a contestar, con el {@code closedBy} de la
	 * primera vez aunque ya pasó su hora, y el intento queda como estaba, sin anotar el pedido de nuevo.
	 */
	@Test
	void otra_entrega_con_la_nota_pendiente_pregunta_de_nuevo_y_no_cambia_nada() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Map<String, Object> primera = body(entregar(curso.alumno(), intento).expectStatus().isOk());
		Object pedidaA = pedidaA(intento);
		vencer(intento);

		Map<String, Object> segunda = body(entregar(curso.alumno(), intento).expectStatus().isOk());

		assertThat(primera).containsEntry("status", "OPEN").containsEntry("gradingPending", true);
		assertThat(segunda).containsEntry("id", intento.toString()).containsEntry("status", "OPEN")
				.containsEntry("gradingPending", true).containsEntry("closedBy", null).containsEntry("score", null);
		assertThat(pedidaA(intento)).isEqualTo(pedidaA);
		assertThat(correccion.fila(intento)).containsEntry("grading_requested_by", "STUDENT");
		assertThat(contenido.programar(desafio).arranques()).extracting(a -> a.by())
				.containsExactly(ClosedBy.STUDENT, ClosedBy.STUDENT);
		assertThat(contenido.programar(desafio).corregidos()).isZero();
		assertThat(oyente.corregidos(intento)).isEmpty();
	}

	/**
	 * Otra entrega cuando la nota ya está: el intento se cierra ahí, con el {@code closedBy} anotado y no con el de
	 * esta entrega. Acá lo había dejado en corrección el vencimiento: aunque ahora entregue el alumno, lo cerró su
	 * hora. El aviso que llega después no liquida de nuevo.
	 */
	@Test
	void otra_entrega_con_la_nota_lista_lo_cierra_con_el_closedBy_anotado() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		vencer(intento);
		sweep.closeExpired(Instant.now());
		assertThat(correccion.fila(intento)).containsEntry("status", "OPEN").containsEntry("grading_requested_by", "EXPIRY");
		contenido.programar(desafio).notaLista();

		Map<String, Object> cerrado = body(entregar(curso.alumno(), intento).expectStatus().isOk());

		assertThat(cerrado).containsEntry("status", "GRADED").containsEntry("closedBy", "EXPIRY")
				.containsEntry("score", 80.0).containsEntry("coinsAwarded", 50).containsEntry("gradingPending", false);
		assertThat(correccion.fila(intento)).containsEntry("closed_by", "EXPIRY").containsEntry("pedida", false);
		assertThat(contenido.programar(desafio).arranques()).extracting(a -> a.by())
				.containsExactly(ClosedBy.EXPIRY, ClosedBy.EXPIRY);
		assertThat(oyente.corregidos(intento)).singleElement()
				.satisfies(e -> assertThat(e.closedBy()).isEqualTo(ClosedBy.EXPIRY));

		correccion.completar(escuela.id(), intento);
		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).isEqualTo(cerrado);
		assertThat(correccion.asientosDeMonedas(intento)).isEqualTo(1);
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * El alumno se retira con el intento en corrección y una vida en juego: el aviso lo cancela sin nota, con el
	 * {@code closedBy} anotado, y libera la vida sin asiento. Otro aviso sobre el cancelado no hace nada y no lanza.
	 */
	@Test
	void el_aviso_de_un_retirado_lo_cancela_y_libera_la_vida_y_otro_aviso_no_hace_nada() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 0, 100);
		intentar(curso.alumno(), desafio);
		contenido.programar(desafio).notaPendiente();
		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(abierto).containsEntry("lifeAtStake", true);
		UUID intento = UUID.fromString((String) abierto.get("id"));
		entregar(curso.alumno(), intento).expectStatus().isOk();
		Desafios.retirar(curso.docente(), curso.inscripcion());

		correccion.completar(escuela.id(), intento);

		Map<String, Object> cancelado = body(get(curso.alumno(), BASE + "/attempts/{id}", intento).expectStatus().isOk());
		assertThat(cancelado).containsEntry("status", "CANCELLED").containsEntry("closedBy", "STUDENT")
				.containsEntry("score", null).containsEntry("lifeLost", null).containsEntry("gradingPending", false);
		assertThat(correccion.fila(intento)).containsEntry("pedida", false);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);
		assertThat(correccion.asientosDeVida(intento)).isZero();
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(1);

		correccion.completar(escuela.id(), intento);
		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).isEqualTo(cancelado);
		assertThat(oyente.corregidos(intento)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * El retiro cae en medio de {@code complete}, después de ver que cursaba: {@code economy} responde
	 * {@code account-closed}, todo se deshace y el intento sigue en corrección. El reintento lo cancela.
	 */
	@Test
	void el_retiro_en_medio_del_aviso_lo_deshace_y_el_reintento_cancela() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 0);
		intentar(curso.alumno(), desafio);
		contenido.programar(desafio).notaPendiente().notaFija(0);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();
		AtomicBoolean retirado = new AtomicBoolean();
		contenido.programar(desafio).alCorregir(() -> {
			if (retirado.compareAndSet(false, true)) {
				Desafios.retirar(curso.docente(), curso.inscripcion());
			}
		});

		assertThatThrownBy(() -> correccion.completar(escuela.id(), intento)).isInstanceOfSatisfying(
				ProblemException.class, e -> assertThat(e.type().code()).isEqualTo("account-closed"));
		assertThat(correccion.fila(intento)).containsEntry("status", "OPEN").containsEntry("pedida", true);

		correccion.completar(escuela.id(), intento);

		assertThat(correccion.fila(intento)).containsEntry("status", "CANCELLED").containsEntry("pedida", false);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);
		assertThat(oyente.corregidos(intento)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Las dos columnas van juntas, solo con un intento abierto y con un {@code closedBy} conocido: la base rechaza lo
	 * demás.
	 */
	@Test
	void la_base_rechaza_una_correccion_a_medias_desconocida_o_en_un_cerrado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		for (String cambio : List.of("grading_requested_at = now()", "grading_requested_by = 'STUDENT'",
				"grading_requested_at = now(), grading_requested_by = 'OTRO'")) {
			rechazado(cambio, intento);
		}
		entregar(curso.alumno(), intento).expectStatus().isOk();
		rechazado("grading_requested_at = now(), grading_requested_by = 'STUDENT'", intento);
	}

	private void rechazado(String cambio, UUID intento) {
		assertThatThrownBy(() -> jdbc.update("UPDATE challenges_attempt SET " + cambio + " WHERE id = ?", intento))
				.as(cambio).hasMessageContaining("challenges_attempt_grading_check");
	}

	/** Un intento de recuperación también queda en corrección; aprobado, devuelve la vida cuando llega la nota, una vez. */
	@Test
	void un_intento_de_recuperacion_en_correccion_devuelve_la_vida_al_llegar_la_nota() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID perdido = publicado(curso, contenido, Map.of(), 0, 0);
		intentar(curso.alumno(), perdido);
		assertThat(intentar(curso.alumno(), perdido)).containsEntry("lifeLost", true);
		UUID desafio = publicado(curso, contenido, Map.of(), 100);
		conCondicion.add(desafio);
		condicion.programar(desafio, OpeningDecision.allowRecovery());
		contenido.programar(desafio).notaPendiente();
		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(abierto).containsEntry("attemptKind", "RECOVERY");
		UUID intento = UUID.fromString((String) abierto.get("id"));

		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("status", "OPEN")
				.containsEntry("gradingPending", true).containsEntry("lifeRecovered", null);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 2);

		correccion.completar(escuela.id(), intento);
		correccion.completar(escuela.id(), intento);

		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).containsEntry("status", "GRADED")
				.containsEntry("passed", true).containsEntry("lifeRecovered", true).containsEntry("coinsAwarded", 0)
				.containsEntry("xpAwarded", 0);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3);
		assertThat(correccion.asientosDeVida(intento)).isEqualTo(1);
		assertThat(oyente.corregidos(intento)).singleElement().satisfies(e -> {
			assertThat(e.attemptKind()).isEqualTo(AttemptKind.RECOVERY);
			assertThat(e.lifeRecovered()).isTrue();
		});
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Un intento en corrección sigue abierto: frena el archivo del desafío y el de la cohorte hasta que llega la nota. */
	@Test
	void un_intento_en_correccion_frena_el_archivo_del_desafio_y_de_la_cohorte() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();

		problema(Desafios.archivar(curso.docente(), desafio), 409, "conflict");
		Desafios.archivarCohorte(curso.docente(), curso.cohorte(), curso.inscripcion()).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(Desafios.PROBLEM + "cohort-archive-blocked")
				.jsonPath("$.reason").isEqualTo("OPEN_CHALLENGE_ATTEMPTS");

		correccion.completar(escuela.id(), intento);
		Desafios.archivar(curso.docente(), desafio).expectStatus().isOk();
		Desafios.archivarCohorte(curso.docente(), curso.cohorte()).expectStatus().isOk();
	}

	/**
	 * Un aviso que no corresponde es un error de quien llama y no toca nada: un intento abierto sin corrección
	 * pedida, uno que no existe y uno de otra organización.
	 */
	@Test
	void un_aviso_sin_correccion_pedida_o_de_otra_organizacion_es_un_error_y_no_toca_nada() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		UUID abierto = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		assertThatThrownBy(() -> correccion.completar(escuela.id(), abierto)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> correccion.completar(escuela.id(), UUID.randomUUID()))
				.isInstanceOf(IllegalStateException.class);
		assertThat(correccion.fila(abierto)).containsEntry("status", "OPEN").containsEntry("pedida", false);

		contenido.programar(desafio).notaPendiente();
		entregar(curso.alumno(), abierto).expectStatus().isOk();
		assertThatThrownBy(() -> correccion.completar(organizations.create().id(), abierto))
				.isInstanceOf(IllegalStateException.class);
		assertThat(correccion.fila(abierto)).containsEntry("status", "OPEN").containsEntry("pedida", true);
		assertThat(contenido.programar(desafio).corregidos()).isZero();
	}

	private void vencer(UUID intento) {
		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 minute' WHERE id = ?", intento);
	}

	private Object pedidaA(UUID intento) {
		return jdbc.queryForObject("SELECT grading_requested_at FROM challenges_attempt WHERE id = ?", Object.class, intento);
	}
}
