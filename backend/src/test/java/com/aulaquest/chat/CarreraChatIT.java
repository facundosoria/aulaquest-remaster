package com.aulaquest.chat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.aulaquest.chat.Chat.Curso;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las carreras del chat, con transacciones e hilos reales ({@code AGENTS.md}, "Cómo se trabaja" n.º 10,
 * {@code carrera-sin-bloqueo}): los números de una sala salen sin saltos aunque escriban muchos a la vez; la hora y lo
 * que se le pregunta a {@code courses} se toman después de esperar la sala. Para lo segundo el test toma la fila de la
 * sala en su propia transacción, espera a que el pedido quede trabado en ella, cambia lo que haga falta, y recién ahí
 * la suelta.
 */
@IntegrationTest
class CarreraChatIT {

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	CarreraChatIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/**
	 * Criterio 7: veinte cuentas escriben a la vez en la misma sala. Los números son 1 a 20, sin repetir ni saltear, y
	 * quien pide "después del último que vi" recibe cada mensaje una vez y en el orden en que se confirmaron. Imprime
	 * lo que tardó cada mensaje (para {@code plan.md}, "Riesgos").
	 */
	@Test
	void veinte_cuentas_escribiendo_a_la_vez_dejan_numeros_seguidos() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		List<RestTestClient> autores = new ArrayList<>();
		autores.add(curso.alumno());
		autores.add(curso.docente());
		for (int i = 2; i < 20; i++) {
			autores.add(chat.alumno(curso, "Autor" + i).client());
		}

		long desde = System.nanoTime();
		List<Integer> estados = simultaneos(autores, cliente -> enviar(cliente, sala, "mensaje a la vez"));
		long ms = (System.nanoTime() - desde) / 1_000_000;

		System.out.println("[chat] 20 cuentas escribiendo a la vez en la misma sala: " + ms + " ms en total, "
				+ (ms / 20.0) + " ms por mensaje");
		assertThat(estados).containsOnly(201);
		List<Long> numeros = numeros(list(mensajes(curso.alumno(), sala, "limit=100").expectStatus().isOk()));
		assertThat(numeros).containsExactlyElementsOf(java.util.stream.LongStream.rangeClosed(1, 20).boxed().toList());
		// Lo nuevo desde cada número no se saltea ninguno.
		for (long visto = 0; visto < 20; visto += 7) {
			assertThat(numeros(list(mensajes(curso.alumno(), sala, "after=" + visto).expectStatus().isOk())))
					.hasSize((int) (20 - visto)).first().isEqualTo(visto + 1);
		}
		// El orden de confirmación es el del número: la hora de envío no retrocede.
		List<Instant> horas = jdbc.queryForList("SELECT sent_at FROM chat_message WHERE room_id = ? ORDER BY seq",
				java.sql.Timestamp.class, sala).stream().map(java.sql.Timestamp::toInstant).toList();
		assertThat(horas).isSorted();
		assertThat(body(salaPorId(curso.alumno(), sala).expectStatus().isOk())).containsEntry("lastSeq", 20);
	}

	/** El mismo id propio enviado a la vez dos veces (un reintento que se cruza) deja un solo mensaje. */
	@Test
	void el_mismo_id_propio_a_la_vez_deja_un_mensaje() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		List<Integer> estados = simultaneos(List.of(curso.alumno(), curso.alumno(), curso.alumno(), curso.alumno()),
				cliente -> enviarConId(cliente, sala, "reintento-1", "hola"));

		assertThat(estados).containsOnly(200, 201).containsOnlyOnce(201);
		assertThat(list(mensajes(curso.alumno(), sala, "").expectStatus().isOk())).hasSize(1);
		assertThat(body(salaPorId(curso.alumno(), sala).expectStatus().isOk())).containsEntry("lastSeq", 1);
	}

	/**
	 * Un pedido que espera la sala toma la hora después de esperar: el mensaje no queda con una hora anterior a lo que
	 * hizo quien la tenía.
	 */
	@Test
	void la_hora_del_mensaje_es_la_de_despues_de_esperar_la_sala() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		Trabado<Map<String, Object>> trabado = trabar(sala, () -> {
		}, () -> body(enviar(curso.alumno(), sala, "esperé la sala").expectStatus().isCreated()));

		Instant enviado = Instant.parse((String) trabado.respuesta().get("sentAt"));
		assertThat(trabado.trabadoA()).isBefore(trabado.soltado());
		assertThat(enviado).as("la hora es posterior a cuando se soltó la sala").isAfterOrEqualTo(trabado.soltado());
	}

	/**
	 * Dos que esperan la misma sala salen con números seguidos y con la hora en el orden del número.
	 */
	@Test
	void dos_que_esperan_la_sala_salen_en_orden() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		Trabado<List<Integer>> trabado = trabar(List.of(sala), 2, () -> {
		}, () -> simultaneos(List.of(curso.alumno(), curso.docente()), cliente -> enviar(cliente, sala, "a la cola")));

		assertThat(trabado.respuesta()).containsOnly(201);
		List<Map<String, Object>> guardados = list(mensajes(curso.alumno(), sala, "").expectStatus().isOk());
		assertThat(numeros(guardados)).containsExactly(1L, 2L);
		assertThat(Instant.parse((String) guardados.get(0).get("sentAt")))
				.isAfterOrEqualTo(trabado.soltado()).isBeforeOrEqualTo(Instant.parse((String) guardados.get(1).get("sentAt")));
	}

	/**
	 * La cohorte se archiva mientras el alumno espera la sala: con lo que {@code courses} dice después de esperar, es 409
	 * y no queda nada. Si se mirara el estado de antes de esperar, el mensaje entraría en una cohorte archivada.
	 */
	@Test
	void una_cohorte_que_se_archiva_mientras_el_alumno_espera_la_sala_es_409_y_no_se_escribe() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		Trabado<Map<String, Object>> trabado = trabar(sala,
				() -> Chat.archivar(curso.docente(), curso.cohorte(), curso.inscripcion()),
				() -> body(enviar(curso.alumno(), sala, "justo antes del archivo")));

		assertThat(trabado.respuesta()).containsEntry("type", PROBLEM + "chat-read-only")
				.containsEntry("reason", "COHORT_ARCHIVED");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, sala)).isZero();
	}

	/** Lo mismo con el personal: {@code confirmOpen} después de esperar. */
	@Test
	void una_cohorte_que_se_archiva_mientras_el_docente_espera_la_sala_es_409_y_no_se_escribe() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		Trabado<Map<String, Object>> trabado = trabar(sala,
				() -> Chat.archivar(curso.docente(), curso.cohorte(), curso.inscripcion()),
				() -> body(enviar(curso.docente(), sala, "justo antes del archivo")));

		assertThat(trabado.respuesta()).containsEntry("type", PROBLEM + "chat-read-only")
				.containsEntry("reason", "COHORT_ARCHIVED");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, sala)).isZero();
	}

	/**
	 * La cohorte se archiva en otra transacción, todavía sin confirmar, cuando el mensaje ya tiene la sala: el mensaje
	 * espera la cohorte (la toma para compartir), y al confirmarse el archivo decide con lo nuevo. Sin esa toma leería
	 * "activa", que es lo último confirmado, y escribiría en una cohorte que se está archivando. El archivo sube la
	 * versión, como el de {@code courses}: si el chat leyera la cohorte antes de tomarla, la toma devolvería otra
	 * versión y el mensaje sería 409 {@code concurrent-modification} en vez de {@code chat-read-only}.
	 */
	@Test
	void una_cohorte_que_se_archiva_sin_confirmar_hace_esperar_al_mensaje_y_es_409() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		Map<String, Object> respuesta = conLaCohorteCambiando(curso.cohorte().id(), true,
				() -> body(enviar(curso.alumno(), sala, "justo mientras se archiva")));

		assertThat(respuesta).containsEntry("type", PROBLEM + "chat-read-only").containsEntry("reason", "COHORT_ARCHIVED");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, sala)).isZero();
	}

	/**
	 * Hallazgo 1 de la revisión: la cohorte cambia sin archivarse (sube la versión, como cualquier cambio que guarda
	 * {@code courses}) mientras el mensaje la espera. El alumno y el docente escriben (201): el chat no deja cargada una
	 * cohorte de antes de esperar, que haría fallar la toma con "conflicting version" (409 {@code concurrent-modification}).
	 */
	@Test
	void un_cambio_de_la_cohorte_sin_confirmar_no_rechaza_el_mensaje_que_la_espera() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		for (RestTestClient autor : List.of(curso.alumno(), curso.docente())) {
			Map<String, Object> respuesta = conLaCohorteCambiando(curso.cohorte().id(), false,
					() -> body(enviar(autor, sala, "mientras la cohorte cambia")));
			assertThat(respuesta).containsKey("seq").doesNotContainKey("type");
		}
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, sala))
				.isEqualTo(2);
	}

	// --- el tope de envío (criterio 8) ----------------------------------------------------------------------------------

	/**
	 * Hallazgo 2 de la revisión: con 9 mensajes en la ventana, dos envíos de la misma cuenta que esperan la sala
	 * cuentan después de esperar: pasa uno y el otro es 429. Contando antes de bloquear, pasarían los dos.
	 */
	@Test
	void dos_envios_de_la_misma_cuenta_que_esperan_la_sala_cuentan_despues_de_esperar() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		insertar(sala, curso.alumnoId(), 1000, SendLimitDeLaSpec.MAX - 1);

		Trabado<List<Integer>> trabado = trabar(List.of(sala), 2, () -> {
		}, () -> simultaneos(List.of(curso.alumno(), curso.alumno()), cliente -> enviar(cliente, sala, "uno más")));

		assertThat(trabado.respuesta()).containsExactlyInAnyOrder(201, 429);
		assertThat(enviadosPor(curso.alumnoId())).isEqualTo(SendLimitDeLaSpec.MAX);
	}

	/**
	 * Hallazgo 3 de la revisión: el tope es por cuenta, también entre salas distintas. Con 9 mensajes en la ventana, la
	 * misma cuenta manda a la vez en seis salas (el test las toma y las suelta juntas): pasa uno y los otros cinco son
	 * 429. Contando sin bloqueo por cuenta, varios cuentan 9 a la vez y pasan.
	 */
	@Test
	void la_misma_cuenta_en_seis_salas_a_la_vez_no_pasa_el_tope() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID docenteId = curso.escuela().user(Role.PROFESSOR).id();
		List<UUID> salas = new ArrayList<>();
		salas.add(salaId(curso.docente(), curso.cohorte().id()));
		while (salas.size() < 6) {
			salas.add(salaId(curso.docente(), Chat.cohorteActiva(curso.docente()).id()));
		}
		insertar(salas.get(0), docenteId, 1000, SendLimitDeLaSpec.MAX - 1);
		List<RestTestClient> pedidos = salas.stream().map(sala -> curso.docente()).toList();
		java.util.concurrent.atomic.AtomicInteger turno = new java.util.concurrent.atomic.AtomicInteger();

		Trabado<List<Integer>> trabado = trabar(salas, salas.size(), () -> {
		}, () -> simultaneos(pedidos, cliente -> enviar(cliente, salas.get(turno.getAndIncrement()), "en todas")));

		assertThat(trabado.respuesta()).containsOnly(201, 429).containsOnlyOnce(201);
		assertThat(enviadosPor(docenteId)).isEqualTo(SendLimitDeLaSpec.MAX);
	}

	/** Los valores del criterio 8, escritos acá para que el test no los tome del código que prueba. */
	private static final class SendLimitDeLaSpec {
		static final int MAX = 10;
	}

	private void insertar(UUID sala, UUID autor, long desde, int cantidad) {
		UUID organizacion = jdbc.queryForObject("SELECT organization_id FROM chat_room WHERE id = ?", UUID.class, sala);
		java.sql.Timestamp ahora = java.sql.Timestamp.from(Instant.now());
		for (int i = 0; i < cantidad; i++) {
			jdbc.update("INSERT INTO chat_message (id, organization_id, room_id, seq, author_id, body, hidden, sent_at)"
					+ " VALUES (?, ?, ?, ?, ?, ?, false, ?)", UUID.randomUUID(), organizacion, sala, desde + i, autor,
					"mensaje " + (desde + i), ahora);
		}
	}

	private int enviadosPor(UUID autor) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE author_id = ?", Integer.class, autor);
	}

	/** El alumno se retira mientras espera la sala: 403, no queda nada. */
	@Test
	void un_alumno_que_se_retira_mientras_espera_la_sala_es_403_y_no_se_escribe() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		Trabado<Map<String, Object>> trabado = trabar(sala, () -> Chat.retirar(curso.docente(), curso.inscripcion()),
				() -> body(enviar(curso.alumno(), sala, "justo antes de irme")));

		assertThat(trabado.respuesta()).containsEntry("type", PROBLEM + "forbidden");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, sala)).isZero();
	}

	// --- directos y bloqueo ---------------------------------------------------------------------------------------------

	/** Dos cuentas que se abren el directo una a la otra, varias veces a la vez: una sola sala; uno la crea, los demás la reciben. */
	@Test
	void abrir_el_mismo_directo_a_la_vez_deja_una_sola_sala() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		var beta = chat.alumno(curso, "Beta");
		List<RestTestClient> pedidos = List.of(curso.alumno(), beta.client(), curso.alumno(), beta.client(),
				curso.alumno(), beta.client());

		List<Integer> estados = simultaneos(pedidos,
				cliente -> abrir(cliente, cliente == beta.client() ? curso.alumnoId() : beta.id()));

		assertThat(estados).containsOnly(200, 201).containsOnlyOnce(201);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_room WHERE kind = 'DIRECT' AND organization_id = ?",
				Integer.class, curso.escuela().id())).isEqualTo(1);
	}

	/**
	 * Un bloqueo que se confirma mientras el mensaje espera la sala: el mensaje decide con el bloqueo de después de
	 * esperar, no con el de antes, y no se escribe.
	 */
	@Test
	void un_bloqueo_que_se_confirma_mientras_el_mensaje_espera_la_sala_es_409() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		var beta = chat.alumno(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.id());

		Trabado<Map<String, Object>> trabado = trabar(directo,
				() -> bloquear(beta.client(), curso.alumnoId()).expectStatus().isNoContent(),
				() -> body(enviar(curso.alumno(), directo, "justo antes del bloqueo")));

		assertThat(trabado.respuesta()).containsEntry("type", PROBLEM + "chat-read-only").containsEntry("reason", "BLOCKED");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, directo)).isZero();
	}

	/** Lo mismo con un retiro: la otra cuenta deja la única cohorte en común mientras el mensaje espera la sala. */
	@Test
	void un_retiro_que_se_confirma_mientras_el_mensaje_espera_la_sala_es_409() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		var beta = chat.inscripto(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.cuenta().id());

		Trabado<Map<String, Object>> trabado = trabar(directo, () -> Chat.retirar(curso.docente(), beta.inscripcion()),
				() -> body(enviar(curso.alumno(), directo, "justo antes del retiro")));

		assertThat(trabado.respuesta()).containsEntry("type", PROBLEM + "chat-read-only")
				.containsEntry("reason", "NO_SHARED_ACTIVE_COHORT");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, directo)).isZero();
	}

	/**
	 * La cohorte en común se está archivando (sin confirmar, subiendo la versión) cuando el mensaje ya tiene la sala: el
	 * mensaje espera la cohorte y, confirmado el archivo, decide con lo nuevo. Sin tomar la cohorte leería "activa" y
	 * escribiría; leyéndola antes de tomarla, la toma fallaría con "conflicting version".
	 */
	@Test
	void una_cohorte_en_comun_que_se_archiva_sin_confirmar_hace_esperar_al_mensaje_del_directo() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		var beta = chat.alumno(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.id());

		Map<String, Object> respuesta = conLaCohorteCambiando(curso.cohorte().id(), true,
				() -> body(enviar(curso.alumno(), directo, "justo mientras se archiva")));

		assertThat(respuesta).containsEntry("type", PROBLEM + "chat-read-only")
				.containsEntry("reason", "NO_SHARED_ACTIVE_COHORT");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, directo))
				.isZero();
	}

	/** Hallazgo 1, en un directo: la cohorte en común cambia sin archivarse mientras el mensaje la espera; se escribe. */
	@Test
	void un_cambio_de_la_cohorte_en_comun_sin_confirmar_no_rechaza_el_mensaje_del_directo() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		var beta = chat.alumno(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.id());

		Map<String, Object> respuesta = conLaCohorteCambiando(curso.cohorte().id(), false,
				() -> body(enviar(curso.alumno(), directo, "mientras la cohorte cambia")));

		assertThat(respuesta).containsKey("seq").doesNotContainKey("type");
	}

	/**
	 * Dos bloqueos de la misma cuenta a la vez cuando le queda un lugar: entra uno y el otro es 409. El test toma la
	 * fila de la cuenta que bloquea, deja que los dos pedidos queden esperando en ella, y la suelta: cada uno cuenta
	 * después de esperar. Sin la fila, los dos contarían 499 y quedarían 501.
	 */
	@Test
	void dos_bloqueos_a_la_vez_con_un_solo_lugar_dejan_500_y_un_409() throws Exception {
		var escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		var beta = chat.alumno(curso, "Beta");
		var gamma = chat.alumno(curso, "Gamma");
		var delta = chat.alumno(curso, "Delta");
		// La fila de la cuenta ya existe (la crea el primer bloqueo) y le queda un lugar.
		bloquear(curso.alumno(), delta.id()).expectStatus().isNoContent();
		jdbc.update("INSERT INTO chat_block (id, organization_id, blocker_id, blocked_id, created_at)"
				+ " SELECT gen_random_uuid(), ?, ?, gen_random_uuid(), now() FROM generate_series(1, 498)", escuela.id(),
				curso.alumnoId());
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT account_id FROM chat_block_owner WHERE account_id = ? FOR UPDATE", curso.alumnoId());
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> aBeta = hilos.submit(() -> bloquear(curso.alumno(), beta.id()).returnResult(String.class).getStatus().value());
			Future<Integer> aGamma = hilos.submit(() -> bloquear(curso.alumno(), gamma.id()).returnResult(String.class).getStatus().value());
			esperarQue(() -> esperando("chat_block_owner") >= 2);
			assertThat(esperando("chat_block_owner")).as("los dos bloqueos esperan la fila de la cuenta").isEqualTo(2);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);

			assertThat(List.of(aBeta.get(30, TimeUnit.SECONDS), aGamma.get(30, TimeUnit.SECONDS))).containsExactlyInAnyOrder(204, 409);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_block WHERE blocker_id = ?", Integer.class,
					curso.alumnoId())).isEqualTo(500);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	/**
	 * Marcar leído a la vez, sin marca previa: una sola fila y gana el número mayor, sea cual sea el que llega primero.
	 */
	@Test
	void marcar_leido_a_la_vez_deja_una_fila_con_el_mayor() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.docente(), curso.cohorte().id());
		for (int i = 0; i < 6; i++) {
			mandar(curso.docente(), sala, "mensaje " + i);
		}
		List<RestTestClient> pedidos = List.of(curso.alumno(), curso.alumno(), curso.alumno(), curso.alumno(),
				curso.alumno(), curso.alumno());
		java.util.concurrent.atomic.AtomicInteger turno = new java.util.concurrent.atomic.AtomicInteger();

		List<Integer> estados = simultaneos(pedidos, cliente -> leido(cliente, sala, turno.incrementAndGet()));

		assertThat(estados).containsOnly(200);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_read_state WHERE room_id = ? AND account_id = ?",
				Integer.class, sala, curso.alumnoId())).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT last_read_seq FROM chat_read_state WHERE room_id = ? AND account_id = ?",
				Long.class, sala, curso.alumnoId())).isEqualTo(6L);
		assertThat(body(salaPorId(curso.alumno(), sala).expectStatus().isOk())).containsEntry("unread", 0);
	}

	// --- cómo se traba una sala -----------------------------------------------------------------------------------------

	record Trabado<T>(T respuesta, Instant trabadoA, Instant soltado) {
	}

	/**
	 * Toma la fila de la sala en su transacción, lanza el pedido, espera a que quede trabado en ella, hace {@code cambio}
	 * (con la sala todavía tomada), espera a que el reloj avance y la suelta.
	 */
	private <T> Trabado<T> trabar(UUID sala, Runnable cambio, Callable<T> pedido) throws Exception {
		return trabar(List.of(sala), 1, cambio, pedido);
	}

	/**
	 * Como {@link #trabar(UUID, Runnable, Callable)}, con varias salas tomadas en la misma transacción, y esperando a
	 * que {@code esperan} pedidos queden trabados antes de soltarlas todas juntas.
	 */
	private <T> Trabado<T> trabar(List<UUID> salas, int esperan, Runnable cambio, Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				for (UUID sala : salas) {
					jdbc.queryForList("SELECT id FROM chat_room WHERE id = ? FOR UPDATE", sala);
				}
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			esperarQue(() -> esperando() >= esperan);
			assertThat(esperando()).as("los pedidos esperan la fila de la sala").isGreaterThanOrEqualTo(esperan);
			Instant trabadoA = Instant.now();
			cambio.run();
			// Que la hora de soltar sea posterior a la de trabar, sin una espera fija.
			while (!Instant.now().isAfter(trabadoA)) {
				Thread.onSpinWait();
			}
			Instant soltado = Instant.now();
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return new Trabado<>(respuesta.get(30, TimeUnit.SECONDS), trabadoA, soltado);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	/**
	 * Cambia la cohorte en otra transacción como lo hace {@code courses} al guardarla (sube {@code version}; con
	 * {@code archivar}, también la archiva), lanza el pedido, espera a que quede esperando la cohorte, y recién ahí
	 * confirma el cambio. Devuelve la respuesta del pedido.
	 */
	private <T> T conLaCohorteCambiando(UUID cohorte, boolean archivar, Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch confirmar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> cambio = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.update("UPDATE courses_cohort SET version = version + 1" + (archivar ? ", status = 'ARCHIVED'" : "")
						+ " WHERE id = ?", cohorte);
				tomada.countDown();
				try {
					confirmar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			esperarQue(() -> esperandoCohorte() >= 1);
			assertThat(esperandoCohorte()).as("el mensaje espera la cohorte").isPositive();
			confirmar.countDown();
			cambio.get(10, TimeUnit.SECONDS);
			return respuesta.get(30, TimeUnit.SECONDS);
		} finally {
			confirmar.countDown();
			hilos.shutdownNow();
		}
	}

	/** Pregunta hasta que se cumpla, de a 10 ms y por 5 s como mucho; quien llama comprueba después. */
	private static void esperarQue(java.util.function.BooleanSupplier condicion) throws InterruptedException {
		long hasta = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (!condicion.getAsBoolean() && System.nanoTime() < hasta) {
			Thread.sleep(10);
		}
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%chat_room%'", Integer.class);
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%" + tabla + "%'", Integer.class);
	}

	private int esperandoCohorte() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%courses_cohort%'", Integer.class);
	}
}
