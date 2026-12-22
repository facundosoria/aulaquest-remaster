package com.aulaquest.chat.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.chat.domain.Message;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.Sender;
import com.aulaquest.chat.domain.port.Messages;
import com.aulaquest.chat.domain.port.RowLocks;
import com.aulaquest.chat.domain.port.Senders;
import com.aulaquest.chat.domain.rules.ChatAccessRules;
import com.aulaquest.chat.domain.rules.ChatLimits;
import com.aulaquest.chat.domain.rules.MessageText;
import com.aulaquest.chat.domain.rules.SendLimit;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Mandar y leer mensajes de una sala.
 *
 * <p><b>Mandar</b>: primero resuelve el acceso de lectura en una transacción aparte y sin bloqueos
 * ({@link ChatAccess#resolve}) y, la primera vez que la cuenta manda, crea su fila de envíos ({@code chat_sender}, en su
 * propia transacción; si dos la crean a la vez, la segunda pierde contra la clave y usa la de la otra); después, en la
 * de escribir, bloquea la sala y la relee ({@link RowLocks#lockRoom}), mira si el id propio ya se usó, toma la cohorte
 * y confirma que puede escribir ({@link ChatAccess#resolveForWrite}), bloquea la fila de envíos de la cuenta
 * ({@link RowLocks#lockSender}) y recién ahí toma la hora, cuenta sus mensajes de los últimos 5 segundos en todas sus
 * salas ({@link SendLimit}), toma el número ({@code last_seq + 1}) y guarda. Como el bloqueo dura hasta el commit,
 * el número sigue el orden en que se confirman los mensajes y "lo nuevo desde el 41" no se saltea ninguno. Lo único
 * que se decide con filas de otro módulo ({@code courses}) se pregunta con la sala bloqueada y a la base
 * ({@code confirmOpen}, {@code confirmStudying}, {@code isValidatedStudent}).
 *
 * <p><b>Fila que bloquea:</b> {@code chat_room} del mensaje ({@code FOR UPDATE}); después, la cohorte para compartir
 * ({@code courses}): la de la sala, o las cohortes en común del par (por id) hasta la primera que sigue activa con las
 * dos cuentas adentro, en un directo; al final, {@code chat_sender} de quien manda ({@code FOR UPDATE}, releída), que
 * ordena los envíos de una cuenta en todas sus salas, así el tope de envío es exacto. Siempre ese orden. Cuesta un
 * bloqueo de fila por cuenta en cada envío: dos mensajes de la misma cuenta a la vez se esperan, aunque sean en salas
 * distintas.
 *
 * <p>El mismo id propio en la misma sala y autor devuelve el mismo mensaje (200) si el texto es el mismo, y 409 si es
 * otro: la misma referencia con otro contenido no es un reintento. Un reintento ya guardado no cuenta para el tope de
 * envío, ni exige poder escribir ahora: devolver lo que ya existe no escribe nada.
 */
@Service
public class MessageService {

	public static final int DEFAULT_LIMIT = 50;
	public static final int MAX_LIMIT = 100;

	/** El mensaje y si se creó ahora ({@code false}: ya estaba, por su id propio). */
	public record Sent(MessageDetails message, boolean created) {
	}

	private final Messages messages;
	private final Senders senders;
	private final RowLocks locks;
	private final ChatAccess access;
	private final MessageViews views;
	private final Clock clock;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;

	public MessageService(Messages messages, Senders senders, RowLocks locks, ChatAccess access, MessageViews views,
			Clock clock, PlatformTransactionManager transactions) {
		this.messages = messages;
		this.senders = senders;
		this.locks = locks;
		this.access = access;
		this.views = views;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
	}

	public Sent send(AuthenticatedUser user, UUID roomId, String clientMessageId, String rawBody) {
		// Lo que se puede revisar sin la base va primero: un texto inválido no hace esperar a nadie.
		String body = MessageText.of(rawBody);
		String ownId = ChatLimits.clientMessageId(clientMessageId);
		// Sin bloqueos: quien no es de la sala recibe su 404 o 403 sin hacer esperar a nadie.
		boolean knownSender = Boolean.TRUE.equals(readOnly.execute(status -> {
			if (!access.resolve(roomId, user).access().isMember()) {
				throw ChatAccess.forbidden();
			}
			return senders.findById(user.accountId()).isPresent();
		}));
		if (!knownSender) {
			createSender(user.accountId());
		}
		return transaction.execute(status -> {
			Room room = locks.lockRoom(roomId).orElseThrow(ChatAccess::notFound);
			if (ownId != null) {
				Message existing = messages.findByRoomIdAndAuthorIdAndClientMessageId(roomId, user.accountId(), ownId)
						.orElse(null);
				if (existing != null) {
					if (!existing.body().equals(body)) {
						throw new ProblemException(ProblemType.CONFLICT,
								"Ese identificador ya se usó en esta sala con otro texto.");
					}
					return new Sent(views.of(List.of(existing), user, false).get(0), false);
				}
			}
			ChatAccessRules.Access allowed = access.resolveForWrite(room, user);
			// El tope es de la cuenta en todas sus salas: sus envíos se ordenan por su fila, y cada uno cuenta lo que
			// los anteriores ya confirmaron.
			locks.lockSender(user.accountId()).orElseThrow();
			// La hora se toma después de todo lo que puede esperar: la sala, la cohorte, la cuenta y las consultas.
			Instant now = clock.instant();
			checkRate(user.accountId(), now);
			Message message = messages.saveAndFlush(new Message(roomId, room.nextSeq(now), user.accountId(), body, ownId, now));
			return new Sent(views.of(List.of(message), user, allowed.canModerate()).get(0), true);
		});
	}

	/**
	 * Los mensajes de la sala, del más viejo al más nuevo: sin cursor, los últimos {@code limit}; con {@code before},
	 * los {@code limit} anteriores a ese número; con {@code after}, los siguientes. Los dos a la vez, o un número
	 * menor a 1, o un {@code limit} fuera de 1 a 100, es 400.
	 */
	public List<MessageDetails> list(AuthenticatedUser user, UUID roomId, Long after, Long before, Integer limit) {
		int size = limit == null ? DEFAULT_LIMIT : limit;
		if (size < 1 || size > MAX_LIMIT) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El límite va de 1 a " + MAX_LIMIT + ".");
		}
		if (after != null && before != null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Se pide con after o con before, no con los dos.");
		}
		if ((after != null && after < 0) || (before != null && before < 1)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El cursor es un número de mensaje.");
		}
		return readOnly.execute(status -> {
			ChatAccess.Resolved resolved = access.resolve(roomId, user);
			List<Message> found;
			if (after != null) {
				found = messages.findByRoomIdAndSeqGreaterThanOrderBySeqAsc(roomId, after, Limit.of(size));
			}
			else {
				found = before != null ? messages.findByRoomIdAndSeqLessThanOrderBySeqDesc(roomId, before, Limit.of(size))
						: messages.findByRoomIdOrderBySeqDesc(roomId, Limit.of(size));
				found = new ArrayList<>(found);
				Collections.reverse(found);
			}
			return views.of(found, user, resolved.access().canModerate());
		});
	}

	private void createSender(UUID accountId) {
		try {
			transaction.executeWithoutResult(status -> senders.saveAndFlush(new Sender(accountId, clock.instant())));
		}
		catch (DataIntegrityViolationException createdByAnother) {
			// La creó otro envío de la misma cuenta a la vez: existe, y se bloquea al mandar.
		}
	}

	private void checkRate(UUID accountId, Instant now) {
		List<Instant> recent = messages.findByAuthorIdAndSentAtAfterOrderBySentAtDesc(accountId,
				now.minus(SendLimit.WINDOW), Limit.of(SendLimit.MAX)).stream().map(Message::sentAt).toList();
		SendLimit.Verdict verdict = SendLimit.check(recent, now);
		if (!verdict.allowed()) {
			throw new ProblemException(ProblemType.CHAT_RATE_LIMITED,
					"Se pueden mandar hasta " + SendLimit.MAX + " mensajes cada " + SendLimit.WINDOW.toSeconds() + " segundos.",
					Map.of("retryAfterSeconds", verdict.retryAfterSeconds()));
		}
	}
}
