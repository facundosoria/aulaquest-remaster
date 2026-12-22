package com.aulaquest.platform.infrastructure.mail;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.aulaquest.platform.domain.MailOutboxEntry;
import com.aulaquest.platform.spi.mail.Mail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Saca los correos de la bandeja: el envío inmediato (después del commit de quien pidió el correo) y la tarea de
 * reintentos usan los mismos métodos.
 *
 * <p><b>Tomar.</b> En una transacción corta se bloquean las filas listas con {@code FOR UPDATE SKIP LOCKED}, se
 * cuenta el intento y se las reserva 60 segundos ({@code next_attempt_at}): dos que toman a la vez no se llevan la
 * misma fila, y uno que llega mientras otro la está mandando la encuentra reservada. La hora de la reserva se toma
 * después de tener el bloqueo. <b>Mandar</b> es fuera de toda transacción, para no tener una conexión tomada
 * mientras el servidor de correo responde. <b>Terminar:</b> si salió, se borra la fila; si no, se vuelve a
 * bloquear la fila (esperando a quien la tenga), se toma la hora y se agenda el reintento con espera creciente. Un
 * reintento que caería después de {@code expires_at} se adelanta a {@code expires_at}: ese es el último intento, a
 * los 15 minutos de creado, y si falla el correo se descarta. Con el servidor caído, los intentos van a los 0 s,
 * 10 s, 40 s, 1:40, 3:40, 7:40 y 15:00 de creado. Un correo que se toma ya vencido sin que sea su último intento, o
 * su último intento con más de un minuto de demora (la aplicación estuvo parada), se descarta sin mandarlo.
 *
 * <p>La entrega es "al menos una vez": si la aplicación cae entre mandar y borrar, pasada la reserva el correo sale
 * otra vez. Nada de lo que se registra trae la dirección ni el cuerpo; de una falla se escribe solo la clase de la
 * causa, porque su mensaje suele repetir la dirección.
 */
@Component
class MailDispatcher {

	static final Duration RESERVATION = Duration.ofSeconds(60);
	static final Duration LIFETIME = Duration.ofMinutes(15);
	/** Cuánto tarde puede tomarse el último intento (el que va al vencer) y todavía mandarse. */
	static final Duration LAST_CALL_GRACE = Duration.ofMinutes(1);
	/**
	 * Cuánto se espera después del intento 1, 2, 3...; del sexto en adelante, lo último. Ninguna espera pasa del
	 * vencimiento: la de 8 minutos, después del intento de los 7:40, se corta a los 15:00.
	 */
	static final List<Duration> BACKOFF = List.of(Duration.ofSeconds(10), Duration.ofSeconds(30),
			Duration.ofMinutes(1), Duration.ofMinutes(2), Duration.ofMinutes(4), Duration.ofMinutes(8));

	private static final Logger log = LoggerFactory.getLogger(MailDispatcher.class);

	private final MailOutboxRepository outbox;
	private final MailTransport transport;
	private final Clock clock;
	private final TransactionTemplate transaction;

	MailDispatcher(MailOutboxRepository outbox, MailTransport transport, Clock clock,
			PlatformTransactionManager transactions) {
		this.outbox = outbox;
		this.transport = transport;
		this.clock = clock;
		// Siempre una transacción propia: el envío inmediato corre en el after-commit de la de quien pidió el
		// correo, que todavía está enganchada al hilo.
		this.transaction = new TransactionTemplate(transactions);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/** El envío inmediato de ese correo, si está listo. Devuelve cuántos tomó (0 o 1). */
	int dispatch(UUID id) {
		return process(now -> outbox.lockDueById(id, now));
	}

	/** La tarea de reintentos: hasta {@code limit} correos listos. Devuelve cuántos tomó. */
	int dispatchDue(int limit) {
		return process(now -> outbox.lockDue(now, Limit.of(limit)));
	}

	private int process(Function<Instant, List<MailOutboxEntry>> lock) {
		List<Taken> taken = transaction.execute(status -> {
			List<MailOutboxEntry> rows = lock.apply(clock.instant());
			// Después del bloqueo: lo que se decide y se sella con la hora es lo de después de esperar.
			Instant now = now();
			List<Taken> mine = new ArrayList<>();
			for (MailOutboxEntry row : rows) {
				if (!row.sendableAt(now, LAST_CALL_GRACE)) {
					outbox.delete(row);
					logDiscarded(row.id(), row.mail(), row.attempts());
					continue;
				}
				row.reserve(now, RESERVATION);
				mine.add(new Taken(row.id(), row.mail(), row.attempts()));
			}
			return mine;
		});
		for (Taken one : taken) {
			send(one);
		}
		return taken.size();
	}

	private void send(Taken one) {
		try {
			transport.deliver(one.mail());
		} catch (RuntimeException failure) {
			failed(one, failure);
			return;
		}
		try {
			transaction.executeWithoutResult(status -> outbox.findForUpdateById(one.id()).ifPresent(outbox::delete));
		} catch (RuntimeException e) {
			// Salió y no se pudo borrar: pasada la reserva sale otra vez (al menos una vez).
			log.error("El correo {} salió pero no se pudo borrar de la bandeja: {}", one.id(), causeOf(e));
		}
	}

	private void failed(Taken one, RuntimeException failure) {
		// El asunto sí (como siempre); la dirección y el cuerpo, nunca.
		log.warn("No se pudo mandar el correo \"{}\" ({}, intento {}): {}", one.mail().subject(), one.id(),
				one.attempts(), causeOf(failure));
		try {
			transaction.executeWithoutResult(status -> outbox.findForUpdateById(one.id()).ifPresent(row -> {
				// La hora, después de esperar la fila.
				Instant now = now();
				if (!row.retryAfter(now, BACKOFF.get(Math.min(row.attempts(), BACKOFF.size()) - 1))) {
					// El que falló era el último intento.
					outbox.delete(row);
					logDiscarded(row.id(), row.mail(), row.attempts());
				}
			}));
		} catch (RuntimeException e) {
			// La reserva de 60 s sigue en pie: el correo se reintenta pasada.
			log.error("No se pudo agendar el reintento del correo {}: {}", one.id(), causeOf(e));
		}
	}

	/** Solo el asunto y los intentos: ni la dirección ni el cuerpo. */
	private static void logDiscarded(UUID id, Mail mail, int attempts) {
		log.warn("Correo {} descartado sin enviar a los {} minutos de creado, tras {} intentos (asunto \"{}\").", id,
				LIFETIME.toMinutes(), attempts, mail.subject());
	}

	/** Solo la clase de la causa: su mensaje y su traza pueden traer la dirección. */
	private static String causeOf(RuntimeException e) {
		return NestedExceptionUtils.getMostSpecificCause(e).getClass().getName();
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private record Taken(UUID id, Mail mail, int attempts) {
	}
}
