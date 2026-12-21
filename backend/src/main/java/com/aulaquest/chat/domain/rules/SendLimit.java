package com.aulaquest.chat.domain.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * El tope de envío: hasta {@value #MAX} mensajes cada 5 segundos por cuenta, los valores del viejo
 * ({@code services/notifications/notificaciones/src/main/resources/application.yml:351-354}). Es exacto, como el
 * viejo (un {@code INCR} atómico por cuenta y ventana: {@code RedisSendRateLimiter.java:18,118-119}): quien manda
 * cuenta sus mensajes en la base con su fila de envíos bloqueada ({@code chat_sender}, después de la sala y de la
 * cohorte) y con la hora tomada después de ese bloqueo, así que dos envíos a la vez de la misma cuenta, aunque sean
 * en salas distintas, no pasan los dos el número {@value #MAX}.
 *
 * <p>La ventana es abierta por el principio: un mensaje enviado hace exactamente 5 segundos ya no cuenta.
 */
public final class SendLimit {

	public static final int MAX = 10;
	public static final Duration WINDOW = Duration.ofSeconds(5);

	private SendLimit() {
	}

	/**
	 * @param allowed si puede mandar otro
	 * @param retryAfter cuánto falta para poder mandarlo; cero si {@code allowed}
	 */
	public record Verdict(boolean allowed, Duration retryAfter) {

		/** Lo que va en {@code Retry-After}: segundos enteros, redondeados hacia arriba, de 1 como mínimo si no pasa. */
		public long retryAfterSeconds() {
			if (allowed) {
				return 0;
			}
			long millis = retryAfter.toMillis();
			return Math.max(1, (millis + 999) / 1000);
		}
	}

	/**
	 * @param sentAt cuándo mandó sus últimos mensajes; los de antes de la ventana se ignoran
	 * @param now la hora de ahora
	 */
	public static Verdict check(List<Instant> sentAt, Instant now) {
		Instant from = now.minus(WINDOW);
		List<Instant> inWindow = sentAt.stream().filter(at -> at.isAfter(from)).sorted(Comparator.reverseOrder())
				.toList();
		if (inWindow.size() < MAX) {
			return new Verdict(true, Duration.ZERO);
		}
		// Puede mandar de nuevo cuando el décimo más reciente sale de la ventana.
		Instant tenth = inWindow.get(MAX - 1);
		return new Verdict(false, Duration.between(now, tenth.plus(WINDOW)));
	}
}
