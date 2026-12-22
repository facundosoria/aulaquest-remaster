package com.aulaquest.platform.infrastructure.mail;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.aulaquest.platform.domain.MailOutboxEntry;
import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La bandeja de salida del correo (criterios 16 a 19 de {@code docs/specs/notifications/spec.md}). Cada test usa su
 * propia dirección: la bandeja y {@link SentMails} son de toda la corrida, y la tarea de reintentos corre sola cada
 * 10 segundos, así que ningún test mira la bandeja entera.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class BandejaCorreoIT {

	private final MailSender sender;
	private final MailDispatcher dispatcher;
	private final MailOutboxRepository outbox;
	private final SentMails sentMails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final PlatformTransactionManager transactions;
	private final ObjectProvider<ScheduledTaskHolder> schedulers;

	@Autowired
	BandejaCorreoIT(MailSender sender, MailDispatcher dispatcher, MailOutboxRepository outbox, SentMails sentMails,
			JdbcTemplate jdbc, PlatformTransactionManager transactions, ObjectProvider<ScheduledTaskHolder> schedulers) {
		this.sender = sender;
		this.dispatcher = dispatcher;
		this.outbox = outbox;
		this.sentMails = sentMails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.transactions = transactions;
		this.schedulers = schedulers;
	}

	/** Criterio 16: dentro de la transacción el correo está guardado y no sale; con el commit sale una vez. */
	@Test
	void un_correo_pedido_en_una_transaccion_que_se_confirma_sale_una_vez_y_la_tabla_queda_vacia() {
		String to = address();

		transaction.executeWithoutResult(status -> {
			sender.send(new Mail(to, "Tu código", "El código es 048213."));
			// count() vacía lo pendiente en la base antes de contar: el correo ya está en la transacción de quien llama.
			assertThat(outbox.count()).as("guardado en la transacción de quien llama").isPositive();
			assertThat(sentMails.attemptsTo(to)).as("todavía no sale").isZero();
		});

		assertThat(sentMails.countTo(to)).isEqualTo(1);
		assertThat(sentMails.attemptsTo(to)).isEqualTo(1);
		assertThat(rowsOf(to)).isZero();
	}

	/** Criterio 16: si quien pidió el correo deshace su transacción, el correo no existe. */
	@Test
	void si_la_transaccion_se_deshace_el_correo_no_sale_ni_queda_en_la_tabla() {
		String to = address();

		transaction.executeWithoutResult(status -> {
			sender.send(new Mail(to, "Tu código", "El código es 048213."));
			status.setRollbackOnly();
		});
		// Una pasada de la tarea de reintentos tampoco lo encuentra.
		dispatcher.dispatchDue(MailRetryTask.BATCH);

		assertThat(sentMails.attemptsTo(to)).isZero();
		assertThat(rowsOf(to)).isZero();
	}

	/** Sin transacción abierta guarda en una propia y pide el envío. */
	@Test
	void sin_transaccion_el_correo_se_guarda_en_una_propia_y_sale() {
		String to = address();

		sender.send(new Mail(to, "Hola", "Texto"));

		assertThat(sentMails.countTo(to)).isEqualTo(1);
		assertThat(rowsOf(to)).isZero();
	}

	/** Los topes de {@code Mail} son los de las columnas: el correo más grande que admite se guarda y sale. */
	@Test
	void el_correo_mas_grande_que_admite_mail_entra_en_la_bandeja_y_sale() {
		String to = "a".repeat(320 - "@aulaquest.test".length()) + "@aulaquest.test";

		sender.send(new Mail(to, "😀".repeat(200), "t".repeat(20_000)));

		assertThat(to).hasSize(320);
		assertThat(sentMails.countTo(to)).isEqualTo(1);
		assertThat(sentMails.lastTo(to).text()).hasSize(20_000);
		assertThat(rowsOf(to)).isZero();
	}

	/** Criterio 17: falla dos veces y después anda; sale en el tercer intento, con la espera creciente. */
	@Test
	void un_servidor_que_falla_dos_veces_y_despues_anda_manda_en_el_tercer_intento() {
		String to = address();
		sentMails.failNext(to, 2);
		try {
			sender.send(new Mail(to, "Tu código", "El código es 048213."));

			assertThat(sentMails.attemptsTo(to)).isEqualTo(1);
			assertThat(sentMails.countTo(to)).isZero();
			assertThat(attemptsInTable(to)).isEqualTo(1);
			assertThat(secondsUntilNextAttempt(to)).as("tras el 1.º fallo, 10 s").isBetween(8L, 10L);

			makeDue(to);
			dispatcher.dispatchDue(100);
			assertThat(sentMails.attemptsTo(to)).isEqualTo(2);
			assertThat(secondsUntilNextAttempt(to)).as("tras el 2.º fallo, 30 s").isBetween(28L, 30L);

			untilSent(to);
			assertThat(sentMails.attemptsTo(to)).isEqualTo(3);
			assertThat(sentMails.countTo(to)).isEqualTo(1);
			assertThat(rowsOf(to)).isZero();
		} finally {
			sentMails.reset(to);
		}
	}

	/**
	 * Criterio 18: un correo que se toma ya vencido (la aplicación estuvo parada y nadie lo intentó a tiempo) se
	 * descarta sin mandarse, y el log lo dice sin la dirección ni el cuerpo. La serie entera de reintentos, con el
	 * reloj, está en el test que sigue.
	 */
	@Test
	void con_el_servidor_caido_el_correo_se_descarta_a_los_15_minutos_y_el_log_no_trae_direccion_ni_cuerpo(
			CapturedOutput output) {
		String vencido = address();
		sentMails.failNext(vencido, 1000);
		try {
			sender.send(new Mail(vencido, "Tu código vencido", "El código secreto es 048213."));
			assertThat(rowsOf(vencido)).isEqualTo(1);

			// Pasaron 16 minutos y su reintento estaba agendado antes del vencimiento: el contenido ya no sirve y no se
			// manda.
			jdbc.update("update platform_mail_outbox set created_at = now() - interval '16 minutes', "
					+ "expires_at = now() - interval '1 minute', next_attempt_at = now() - interval '2 minutes' "
					+ "where recipient = ?", vencido);
			dispatcher.dispatchDue(100);

			assertThat(sentMails.attemptsTo(vencido)).as("vencido: ni se intenta").isEqualTo(1);
			assertThat(rowsOf(vencido)).isZero();
			assertThat(output).contains("descartado sin enviar a los 15 minutos", "Tu código vencido");
			assertThat(output).doesNotContain(vencido).doesNotContain("048213").doesNotContain("secreto");
		} finally {
			sentMails.reset(vencido);
		}
	}

	/**
	 * Criterio 18 con la serie entera, con un reloj del test: con el servidor caído, los intentos van a los 0 s, 10 s,
	 * 40 s, 1:40, 3:40 y 7:40 de creado (esperas de 10 s, 30 s, 1, 2 y 4 minutos); la espera de 8 minutos se corta en
	 * el vencimiento, así que el último intento es a los 15 minutos de creado, y al fallar ese el correo se descarta.
	 * Antes de cada intento, un microsegundo antes, el correo no está listo. El log lo dice sin la dirección ni el
	 * cuerpo.
	 */
	@Test
	void con_el_servidor_caido_se_reintenta_hasta_los_15_minutos_de_creado_y_ahi_se_descarta(CapturedOutput output) {
		String to = address();
		Serie serie = new Serie(to);
		sentMails.failNext(to, 1000);
		try {
			for (int intento = 1; intento <= SERIE.size(); intento++) {
				serie.intentar(intento);
				assertThat(rowsOf(to)).as("tras el intento %d", intento).isEqualTo(intento < SERIE.size() ? 1 : 0);
			}

			assertThat(sentMails.attemptsTo(to)).isEqualTo(7);
			assertThat(sentMails.countTo(to)).isZero();
			assertThat(output).contains("Correo " + serie.id + " descartado sin enviar a los 15 minutos de creado, tras 7 "
					+ "intentos (asunto \"Tu enlace\")");
			assertThat(output).doesNotContain(to).doesNotContain("abc123").doesNotContain("secreto");
		} finally {
			sentMails.reset(to);
		}
	}

	/**
	 * Lo que pide la spec ("se reintenta mientras su contenido sirve"): si el servidor vuelve después del sexto intento
	 * (a los 9 minutos, por ejemplo), el correo sigue en la bandeja y sale en el último intento. Y un último intento
	 * que se toma más de un minuto tarde (la aplicación estuvo parada) ya no se manda: se descarta.
	 */
	@Test
	void si_el_servidor_vuelve_antes_de_los_15_minutos_el_correo_sale_en_el_ultimo_intento() {
		String vuelve = address();
		String tarde = address();
		Serie aTiempo = new Serie(vuelve);
		Serie conDemora = new Serie(tarde);
		sentMails.failNext(vuelve, 6);
		sentMails.failNext(tarde, 1000);
		try {
			for (int intento = 1; intento <= 6; intento++) {
				aTiempo.intentar(intento);
				conDemora.intentar(intento);
			}
			aTiempo.reloj.set(aTiempo.creado.plus(Duration.ofMinutes(9)));
			assertThat(aTiempo.dispatcher.dispatch(aTiempo.id)).as("a los 9 minutos sigue esperando").isZero();
			assertThat(rowsOf(vuelve)).isEqualTo(1);

			aTiempo.intentar(7);
			assertThat(sentMails.countTo(vuelve)).isEqualTo(1);
			assertThat(rowsOf(vuelve)).isZero();

			conDemora.reloj.set(conDemora.creado.plus(MailDispatcher.LIFETIME).plus(MailDispatcher.LAST_CALL_GRACE)
					.plusNanos(1000));
			assertThat(conDemora.dispatcher.dispatch(conDemora.id)).as("tarde: no se manda").isZero();
			assertThat(sentMails.attemptsTo(tarde)).isEqualTo(6);
			assertThat(rowsOf(tarde)).isZero();
		} finally {
			sentMails.reset(vuelve);
			sentMails.reset(tarde);
		}
	}

	/** Criterio 19: el envío inmediato y la tarea de reintentos, a la vez sobre el mismo correo: sale una sola vez. */
	@Test
	void tres_envios_a_la_vez_sobre_el_mismo_correo_lo_mandan_una_sola_vez() throws Exception {
		String to = address();
		UUID id = insert(to);
		CountDownLatch inDelivery = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		sentMails.beforeDelivery(to, mail -> {
			inDelivery.countDown();
			await(release);
		});
		ExecutorService threads = Executors.newFixedThreadPool(3);
		try {
			CountDownLatch go = new CountDownLatch(1);
			List<Future<Integer>> takers = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				takers.add(threads.submit(() -> {
					await(go);
					return dispatcher.dispatch(id);
				}));
			}
			go.countDown();
			assertThat(inDelivery.await(10, TimeUnit.SECONDS)).isTrue();

			// Mientras el ganador tiene el correo en el servidor, los otros dos vuelven sin haberlo tomado: si lo
			// hubieran tomado, estarían esperando ahí adentro y no volverían.
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
			while (takers.stream().filter(Future::isDone).count() < 2 && System.nanoTime() < deadline) {
				sleep(5);
			}
			List<Integer> taken = new ArrayList<>();
			for (Future<Integer> taker : takers) {
				if (taker.isDone()) {
					taken.add(taker.get());
				}
			}
			assertThat(taken).as("los que no lo ganaron ya volvieron, sin tomarlo").containsExactly(0, 0);
			assertThat(sentMails.attemptsTo(to)).isEqualTo(1);

			release.countDown();
			int winners = 0;
			for (Future<Integer> taker : takers) {
				winners += taker.get(10, TimeUnit.SECONDS);
			}
			assertThat(winners).isEqualTo(1);
			assertThat(sentMails.countTo(to)).isEqualTo(1);
			assertThat(sentMails.attemptsTo(to)).isEqualTo(1);
			assertThat(rowsOf(to)).isZero();
		} finally {
			release.countDown();
			threads.shutdownNow();
			sentMails.reset(to);
		}
	}

	/**
	 * Criterio 19, el cruce que de verdad pasa: la tarea de reintentos corre mientras el envío inmediato tiene el
	 * correo en el servidor. Tomar es una transacción corta, así que la fila ya no está bloqueada: lo único que la
	 * frena es la reserva de 60 s. Sin la reserva, la tarea toma el correo, se queda esperando al servidor como el
	 * inmediato y el correo sale dos veces.
	 */
	@Test
	void la_tarea_de_reintentos_no_toma_el_correo_que_el_envio_inmediato_esta_mandando() throws Exception {
		String to = address();
		UUID id = insert(to);
		CountDownLatch inDelivery = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		sentMails.beforeDelivery(to, mail -> {
			inDelivery.countDown();
			await(release);
		});
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> inmediato = threads.submit(() -> dispatcher.dispatch(id));
			assertThat(inDelivery.await(10, TimeUnit.SECONDS)).isTrue();

			// La pasada entera de la tarea vuelve mientras el inmediato sigue en el servidor.
			Future<Integer> tarea = threads.submit(() -> dispatcher.dispatchDue(100));
			try {
				tarea.get(5, TimeUnit.SECONDS);
			} catch (TimeoutException tomoElCorreo) {
				throw new AssertionError("la tarea de reintentos tomó el correo que el envío inmediato estaba mandando");
			}
			assertThat(sentMails.attemptsTo(to)).isEqualTo(1);

			release.countDown();
			inmediato.get(10, TimeUnit.SECONDS);
			assertThat(sentMails.countTo(to)).isEqualTo(1);
			assertThat(sentMails.attemptsTo(to)).isEqualTo(1);
			assertThat(rowsOf(to)).isZero();
		} finally {
			release.countDown();
			threads.shutdownNow();
			sentMails.reset(to);
		}
	}

	/**
	 * Lo que se sella con la hora es lo de después de esperar: si al fallar el envío otro tiene la fila bloqueada, el
	 * reintento se agenda a partir de cuando se la soltó y no de cuando se empezó a esperar.
	 */
	@Test
	void el_reintento_se_agenda_con_la_hora_de_despues_de_esperar_la_fila() throws Exception {
		String to = address();
		UUID id = insert(to);
		CountDownLatch inDelivery = new CountDownLatch(1);
		CountDownLatch fail = new CountDownLatch(1);
		sentMails.failNext(to, 1);
		sentMails.beforeDelivery(to, mail -> {
			inDelivery.countDown();
			await(fail);
		});
		ExecutorService thread = Executors.newSingleThreadExecutor();
		try {
			Future<Integer> sending = thread.submit(() -> dispatcher.dispatch(id));
			assertThat(inDelivery.await(10, TimeUnit.SECONDS)).isTrue();

			Instant released = transaction.execute(status -> {
				jdbc.queryForObject("select id from platform_mail_outbox where id = ? for update", UUID.class, id);
				fail.countDown();
				sleep(400);
				return Instant.now().truncatedTo(ChronoUnit.MICROS);
			});
			// La transacción confirma al volver de execute; el envío que esperaba sigue con la fila.
			assertThat(sending.get(10, TimeUnit.SECONDS)).isEqualTo(1);

			Instant next = nextAttemptAt(to);
			assertThat(next).as("10 s después de soltar la fila, no de empezar a esperarla")
					.isAfterOrEqualTo(released.plusSeconds(10));
		} finally {
			fail.countDown();
			thread.shutdownNow();
			sentMails.reset(to);
		}
	}

	/** Sin esto la tarea existe pero no corre y un correo que falló una vez no sale nunca. */
	@Test
	void la_tarea_de_reintentos_esta_programada_cada_10_segundos() {
		assertThat(schedulers.stream().flatMap(holder -> holder.getScheduledTasks().stream()))
				.anySatisfy(scheduled -> {
					assertThat(scheduled.getTask()).isInstanceOf(FixedDelayTask.class);
					assertThat(((FixedDelayTask) scheduled.getTask()).getIntervalDuration().toSeconds()).isEqualTo(10);
					assertThat(scheduled.toString()).contains("MailRetryTask.retry");
				});
	}

	/** Cuándo va cada intento, contado desde que se creó el correo (criterio 18). */
	private static final List<Duration> SERIE = List.of(Duration.ZERO, Duration.ofSeconds(10), Duration.ofSeconds(40),
			Duration.ofSeconds(100), Duration.ofSeconds(220), Duration.ofSeconds(460), Duration.ofMinutes(15));

	/**
	 * Un correo con su propio {@link MailDispatcher} y un reloj del test. El reloj empieza un día adelante: la tarea de
	 * reintentos de verdad, con el reloj de verdad, no llega a ver este correo.
	 */
	private final class Serie {

		final Reloj reloj = new Reloj(Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.MICROS));
		final Instant creado = reloj.instant();
		final MailDispatcher dispatcher = new MailDispatcher(outbox, sentMails, reloj, transactions);
		final UUID id;

		Serie(String to) {
			id = transaction.execute(status -> outbox.save(new MailOutboxEntry(
					new Mail(to, "Tu enlace", "El enlace secreto es token=abc123."), creado,
					creado.plus(MailDispatcher.LIFETIME))).id());
		}

		/** Un microsegundo antes del intento n no está listo; en su momento, se toma. */
		void intentar(int intento) {
			Instant cuando = creado.plus(SERIE.get(intento - 1));
			if (intento > 1) {
				reloj.set(cuando.minusNanos(1000));
				assertThat(dispatcher.dispatch(id)).as("un microsegundo antes del intento %d", intento).isZero();
			}
			reloj.set(cuando);
			assertThat(dispatcher.dispatch(id)).as("el intento %d, a los %s de creado", intento, SERIE.get(intento - 1))
					.isEqualTo(1);
		}
	}

	/** Un reloj que el test mueve a mano. */
	private static final class Reloj extends Clock {

		private volatile Instant now;

		Reloj(Instant now) {
			this.now = now;
		}

		void set(Instant now) {
			this.now = now;
		}

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}
	}

	private UUID insert(String to) {
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		return transaction.execute(status -> outbox
				.save(new MailOutboxEntry(new Mail(to, "Hola", "Texto"), now, now.plus(MailDispatcher.LIFETIME))).id());
	}

	private void untilSent(String to) {
		for (int pass = 0; pass < 100 && sentMails.countTo(to) == 0; pass++) {
			makeDue(to);
			dispatcher.dispatchDue(100);
			sleep(20);
		}
		assertThat(sentMails.countTo(to)).isEqualTo(1);
	}

	private void makeDue(String to) {
		jdbc.update("update platform_mail_outbox set next_attempt_at = now() - interval '1 second' where recipient = ?", to);
	}

	private int rowsOf(String to) {
		return jdbc.queryForObject("select count(*) from platform_mail_outbox where recipient = ?", Integer.class, to);
	}

	private int attemptsInTable(String to) {
		return jdbc.queryForObject("select attempts from platform_mail_outbox where recipient = ?", Integer.class, to);
	}

	private Instant nextAttemptAt(String to) {
		return jdbc.queryForObject("select next_attempt_at from platform_mail_outbox where recipient = ?",
				Timestamp.class, to).toInstant();
	}

	private long secondsUntilNextAttempt(String to) {
		return Instant.now().until(nextAttemptAt(to), ChronoUnit.SECONDS);
	}

	private static String address() {
		return "bandeja-" + UUID.randomUUID() + "@aulaquest.test";
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(10, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
