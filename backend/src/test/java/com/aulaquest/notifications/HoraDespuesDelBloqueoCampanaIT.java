package com.aulaquest.notifications;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Marcar leído lee y después escribe una fila compartida (su hora de lectura): bloquea la fila, la relee y toma la
 * hora después de esperar. Cada test tiene a otra transacción, con transacciones reales, sosteniendo la fila
 * mientras el pedido llega, y la suelta a los 600 ms.
 */
@IntegrationTest
class HoraDespuesDelBloqueoCampanaIT {

	private static final String BASE = "/api/v1/notifications";
	private static final Duration HOLD = Duration.ofMillis(600);

	private final TestOrganizations organizations;
	private final Avisos avisos;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	HoraDespuesDelBloqueoCampanaIT(TestOrganizations organizations, Inbox inbox, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.avisos = new Avisos(inbox, jdbc);
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** La hora del pedido que esperó la fila es posterior a cuando se la soltó, no a cuando empezó a esperar. */
	@Test
	void marcar_un_aviso_que_espera_la_fila_lleva_la_hora_de_despues_del_bloqueo() throws Exception {
		TestOrganization escuela = organizations.create();
		UUID aviso = avisos.sembrar(escuela, escuela.user(Role.STUDENT).id(), "Matrices", Duration.ofMinutes(1));
		RestTestClient cliente = escuela.as(Role.STUDENT);
		cliente.get().uri(BASE + "/unread-count").exchange().expectStatus().isOk();

		Instant released = whileAnotherHoldsTheRow(List.of(aviso), null, () ->
				cliente.post().uri(BASE + "/{id}/read", aviso).exchange().expectStatus().isOk());

		assertThat(readAt(aviso)).as("la hora de lectura es de después de que se soltó la fila")
				.isAfterOrEqualTo(released);
	}

	/** Dos marcas a la vez: gana la primera, y la segunda ve su hora en vez de pisarla con la suya. */
	@Test
	void dos_marcas_a_la_vez_dejan_la_hora_de_la_primera() throws Exception {
		TestOrganization escuela = organizations.create();
		UUID aviso = avisos.sembrar(escuela, escuela.user(Role.STUDENT).id(), "Matrices", Duration.ofMinutes(1));
		RestTestClient cliente = escuela.as(Role.STUDENT);
		cliente.get().uri(BASE + "/unread-count").exchange().expectStatus().isOk();
		// La primera marca ya la hizo quien tiene la fila: la deja leída hace una hora y todavía no confirmó.
		Instant first = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);

		whileAnotherHoldsTheRow(List.of(aviso), "update notifications_notification set read_at = ? where id = ?",
				() -> cliente.post().uri(BASE + "/{id}/read", aviso).exchange().expectStatus().isOk().expectBody()
						.jsonPath("$.readAt").isEqualTo(first.toString()), Timestamp.from(first), aviso);

		assertThat(readAt(aviso)).isEqualTo(first);
	}

	/**
	 * Marcar todos espera la fila que otro tiene: lo que el otro dejó leído no se pisa, y lo demás lleva la hora de
	 * después de esperar.
	 */
	@Test
	void marcar_todos_que_espera_una_fila_no_pisa_lo_que_otro_ya_marco_y_toma_la_hora_de_despues() throws Exception {
		TestOrganization escuela = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();
		UUID uno = avisos.sembrar(escuela, alumno, "Uno", Duration.ofMinutes(2));
		UUID dos = avisos.sembrar(escuela, alumno, "Dos", Duration.ofMinutes(1));
		RestTestClient cliente = escuela.as(Role.STUDENT);
		cliente.get().uri(BASE + "/unread-count").exchange().expectStatus().isOk();
		Instant first = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);
		// Quien tiene la fila más chica en el orden de id la deja leída; la otra la marca marcar-todos.
		UUID held = uno.compareTo(dos) < 0 ? uno : dos;
		UUID other = held.equals(uno) ? dos : uno;

		Instant released = whileAnotherHoldsTheRow(List.of(held),
				"update notifications_notification set read_at = ? where id = ?",
				() -> cliente.post().uri(BASE + "/read-all").exchange().expectStatus().isOk().expectBody()
						.jsonPath("$.updated").isEqualTo(1), Timestamp.from(first), held);

		assertThat(readAt(held)).as("lo que el otro ya había marcado no se pisa").isEqualTo(first);
		assertThat(readAt(other)).as("lo demás lleva la hora de después de esperar").isAfterOrEqualTo(released);
	}

	/**
	 * Otra transacción toma esas filas, aplica {@code update} si hay, y las suelta a los {@link #HOLD}; mientras las
	 * tiene, corre {@code request}. @return cuándo las soltó
	 */
	private Instant whileAnotherHoldsTheRow(List<UUID> rows, String update, Runnable request,
			Object... updateArgs) throws Exception {
		ExecutorService holder = Executors.newSingleThreadExecutor();
		try {
			CountDownLatch locked = new CountDownLatch(1);
			Future<Instant> released = holder.submit(() -> transaction.execute(status -> {
				for (UUID row : rows) {
					jdbc.queryForObject("select id from notifications_notification where id = ? for update", UUID.class,
							row);
				}
				if (update != null) {
					jdbc.update(update, updateArgs);
				}
				locked.countDown();
				sleep(HOLD.toMillis());
				return Instant.now().truncatedTo(ChronoUnit.MICROS);
			}));
			assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
			request.run();
			return released.get(10, TimeUnit.SECONDS);
		} finally {
			holder.shutdownNow();
		}
	}

	private Instant readAt(UUID aviso) {
		return jdbc.queryForObject("select read_at from notifications_notification where id = ?", Timestamp.class, aviso)
				.toInstant();
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
