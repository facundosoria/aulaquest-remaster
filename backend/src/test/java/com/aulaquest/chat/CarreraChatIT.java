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

		Trabado<List<Integer>> trabado = trabar(sala, () -> {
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
	 * "activa", que es lo último confirmado, y escribiría en una cohorte que se está archivando.
	 */
	@Test
	void una_cohorte_que_se_archiva_sin_confirmar_hace_esperar_al_mensaje_y_es_409() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch confirmar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> archivo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", curso.cohorte().id());
				tomada.countDown();
				try {
					confirmar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Map<String, Object>> respuesta = hilos
					.submit(() -> body(enviar(curso.alumno(), sala, "justo mientras se archiva")));
			for (int i = 0; i < 200 && esperandoCohorte() < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperandoCohorte()).as("el mensaje espera la cohorte").isPositive();
			confirmar.countDown();
			archivo.get(10, TimeUnit.SECONDS);

			assertThat(respuesta.get(30, TimeUnit.SECONDS)).containsEntry("type", PROBLEM + "chat-read-only")
					.containsEntry("reason", "COHORT_ARCHIVED");
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, sala))
					.isZero();
		} finally {
			confirmar.countDown();
			hilos.shutdownNow();
		}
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
	 * (con la sala todavía tomada), deja pasar un rato y la suelta.
	 */
	private <T> Trabado<T> trabar(UUID sala, Runnable cambio, Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM chat_room WHERE id = ? FOR UPDATE", sala);
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			for (int i = 0; i < 200 && esperando() < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando()).as("el pedido espera la fila de la sala").isPositive();
			Instant trabadoA = Instant.now();
			cambio.run();
			Thread.sleep(300);
			Instant soltado = Instant.now();
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return new Trabado<>(respuesta.get(30, TimeUnit.SECONDS), trabadoA, soltado);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%chat_room%'", Integer.class);
	}

	private int esperandoCohorte() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%courses_cohort%'", Integer.class);
	}
}
