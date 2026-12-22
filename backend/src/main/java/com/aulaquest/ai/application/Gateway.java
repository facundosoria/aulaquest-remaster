package com.aulaquest.ai.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.QuotaCounter;
import com.aulaquest.ai.domain.UsageRecord;
import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.domain.rules.Breaker;
import com.aulaquest.ai.domain.rules.CostEstimate;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.ai.domain.rules.PersonBrake;
import com.aulaquest.ai.domain.rules.PersonData;
import com.aulaquest.ai.domain.rules.PromptAssembler;
import com.aulaquest.ai.domain.rules.PromptMessage;
import com.aulaquest.ai.domain.rules.Quota;
import com.aulaquest.ai.domain.rules.ReplyCleaner;
import com.aulaquest.ai.domain.rules.RetryPolicy;
import com.aulaquest.ai.spi.AiActor;
import com.aulaquest.ai.spi.AiFunction;
import com.aulaquest.ai.spi.AiGateway;
import com.aulaquest.ai.spi.AiProblem;
import com.aulaquest.ai.spi.AiReply;
import com.aulaquest.ai.spi.AiRequest;
import com.aulaquest.ai.spi.AiTurn;
import com.aulaquest.ai.spi.PersonText;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La puerta a los modelos, en tres pasos: <b>reservar</b> cupo (una transacción corta), <b>llamar</b> al proveedor
 * (sin transacción ni conexión de la base) y <b>ajustar</b> (otra transacción corta). Las dos bloquean el contador
 * de la organización y después el del usuario; ninguna va anidada en otra.
 *
 * <p><b>Cupo.</b> Se reserva antes de llamar la salida máxima más una estimación de la entrada. El gasto real se
 * anota aunque sea mayor: la respuesta ya está pagada, y los pedidos siguientes se cortan. Por cada pedido en curso
 * se puede pasar como mucho en 2/3 de los bytes ASCII de la entrada más 16 por mensaje; si además el proveedor
 * ignora la salida máxima, en lo que su respuesta pase de ella. Del usuario solo se
 * gasta un pedido que anduvo. De la organización, además, lo que el proveedor pudo haber cobrado: una respuesta
 * inservible, o un plazo vencido (se anota la reserva entera).
 *
 * <p><b>Si la aplicación se cae</b> (o falla la base) entre la reserva y el ajuste, la reserva queda en los
 * contadores de ese día y cuenta contra los topes hasta que termina el día UTC: se frena de más, nunca de menos.
 * Ese pedido no queda en {@code ai_usage}. No hay una tarea que la libere.
 *
 * <p><b>Topes.</b> La IA de una organización está apagada hasta que su administrador la prende. Los topes son los
 * que guardó, nunca más que los techos de la instalación, y se leen con los contadores ya bloqueados.
 *
 * <p><b>Frenos en memoria</b> (una sola instancia), antes de tocar la base: una llamada en curso por persona; con
 * varias fallas propias seguidas, la persona espera ({@link PersonBrake}); y un tope de pedidos en curso en toda la
 * instalación. Cuentan para la persona las fallas que dependen de lo que mandó (rechazo del pedido, respuesta vacía
 * o inservible), no las del proveedor caído.
 *
 * <p><b>Consumo.</b> Deja fila el pedido que llegó al proveedor. El que se rechaza sin llamarlo (tope, apagada,
 * frenos, cortacircuitos abierto o sin proveedor) no deja ninguna.
 *
 * <p>Los tokens que informa el proveedor se acotan: la entrada, a los bytes de lo que se mandó (más el armado de
 * cada mensaje); la salida, a lo mayor entre la salida máxima pedida y los bytes de lo que devolvió. Sin informar
 * (o en cero) vale la estimación.
 *
 * <p>Ni el pedido, ni la respuesta, ni el mensaje de una excepción del proveedor se escriben en el log.
 */
@Service
public class Gateway implements AiGateway {

	private static final Logger log = LoggerFactory.getLogger(Gateway.class);
	/** Lo que el armado de un mensaje puede sumar a la cuenta de tokens del proveedor. */
	private static final int TOKENS_PER_MESSAGE = 16;
	private static final int BUSY_RETRY_SECONDS = 5;
	/** De cuántas personas se recuerdan las fallas. */
	private static final int REMEMBERED_PEOPLE = 10_000;

	private record Caller(UUID organization, UUID account) {
	}

	/** Lo reservado: cuándo y en qué día, cuánto, y la estimación y el máximo de la entrada. */
	private record Reservation(Instant at, LocalDate day, Quota.Amount amount, long estimatedInput, long inputCap) {
	}

	/** Cómo terminó la llamada. {@code reply} es {@code null} si no anduvo; {@code answer}, si no hubo respuesta. */
	private record Call(UsageRecord.Outcome outcome, FailureKind failure, int attempts, ReplyCleaner.Cleaned reply,
			ModelAnswer answer, long latencyMs) {
	}

	private final ModelProvider provider;
	private final AiInstallation installation;
	private final OrgSettings settings;
	private final QuotaCounters counters;
	private final UsageRecords usage;
	private final TransactionTemplate transaction;
	private final Clock clock;
	private final Breaker breaker;
	private final Semaphore slots;
	private final PersonBrake<Caller> brake;

	public Gateway(ModelProvider provider, AiInstallation installation, OrgSettings settings, QuotaCounters counters,
			UsageRecords usage, PlatformTransactionManager transactions, Clock clock) {
		this.provider = provider;
		this.installation = installation;
		this.settings = settings;
		this.counters = counters;
		this.usage = usage;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
		this.breaker = new Breaker(clock, installation.breakerMinCalls(), installation.breakerFailureRate(),
				installation.breakerOpenWait());
		this.slots = new Semaphore(installation.maxConcurrentCalls());
		this.brake = new PersonBrake<>(clock, installation.maxUserFailures(), installation.userFailureWindow(),
				REMEMBERED_PEOPLE);
	}

	@Override
	public AiReply complete(AiActor actor, AiRequest request) {
		// Con una transacción (o un alcance sin ella) la conexión podría quedar tomada durante la llamada.
		if (TransactionSynchronizationManager.isSynchronizationActive()
				|| TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalTransactionStateException("AiGateway.complete se llama sin transacción");
		}
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se llama a un modelo");
		}
		Objects.requireNonNull(actor, "Falta quién pide");
		ModelPrompt prompt = assemble(request);
		Caller caller = new Caller(TenantScope.current().orElseThrow(), actor.accountId());
		if (!brake.enter(caller)) {
			throw quotaExceeded("Ya tenés una consulta en curso: esperá su respuesta.", installation.tutorTimeout());
		}
		try {
			brake.blockedFor(caller).ifPresent(wait -> {
				throw quotaExceeded("Varias consultas seguidas no se pudieron responder. Probá más tarde.", wait);
			});
			return answer(caller, request, prompt);
		} finally {
			brake.leave(caller);
		}
	}

	/** Con un lugar de los de la instalación: reservar, llamar y ajustar. */
	private AiReply answer(Caller caller, AiRequest request, ModelPrompt prompt) {
		if (!slots.tryAcquire()) {
			throw new ProblemException(AiProblem.AI_UNAVAILABLE,
					"Hay demasiadas consultas a la IA en este momento. Probá de nuevo en unos segundos.",
					Map.of("retryAfterSeconds", BUSY_RETRY_SECONDS));
		}
		try {
			Reservation reservation = reserve(request.function(), caller.account(), prompt);
			Call call = call(prompt, installation.tutorTimeout());
			if (dependsOnTheRequest(call.failure())) {
				brake.failed(caller);
			}
			settle(caller.account(), request, reservation, call);
			if (call.reply() == null) {
				throw new ProblemException(AiProblem.AI_UNAVAILABLE, "La IA no está disponible en este momento.");
			}
			return new AiReply(call.reply().text(), call.reply().truncated(),
					Math.toIntExact(inputTokens(reservation, call.answer())),
					Math.toIntExact(outputTokens(call.answer())));
		} finally {
			slots.release();
		}
	}

	/** Las fallas que puede provocar quien escribe; el proveedor caído, lento o mal configurado no es culpa suya. */
	private static boolean dependsOnTheRequest(FailureKind failure) {
		return failure == FailureKind.HTTP_REJECTED || failure == FailureKind.EMPTY_REPLY
				|| failure == FailureKind.INVALID_REPLY;
	}

	private ModelPrompt assemble(AiRequest request) {
		if (request == null || request.function() == null) {
			throw new IllegalArgumentException("Falta la función del pedido");
		}
		String instruction = InstructionCatalog.instruction(request.function(), request.instructionKey());
		if (request.context() == null || request.turns() == null) {
			throw new IllegalArgumentException("Faltan el contexto o los turnos");
		}
		List<PromptMessage> turns = request.turns().stream().map(Gateway::message).toList();
		PersonText person = request.redactWith();
		PromptAssembler.Prompt prompt = PromptAssembler.assemble(instruction, request.context(), turns,
				person == null
						? new PersonData(null, null, null, null)
						: new PersonData(person.firstNames(), person.lastNames(), person.email(),
								person.studentNumber()));
		return new ModelPrompt(prompt.instruction(), prompt.messages(), installation.maxOutputTokens());
	}

	private static PromptMessage message(AiTurn turn) {
		if (turn == null || turn.role() == null || turn.text() == null) {
			throw new IllegalArgumentException("Un turno está incompleto");
		}
		return new PromptMessage(turn.role() == AiTurn.Role.PERSON ? PromptMessage.Role.PERSON
				: PromptMessage.Role.MODEL, turn.text());
	}

	private Reservation reserve(AiFunction function, UUID account, ModelPrompt prompt) {
		long estimated = Quota.reservedInputTokens(
				new PromptAssembler.Prompt(prompt.instruction(), prompt.messages()));
		long bytes = prompt.instruction().getBytes(StandardCharsets.UTF_8).length;
		for (PromptMessage message : prompt.messages()) {
			bytes += message.text().getBytes(StandardCharsets.UTF_8).length;
		}
		long inputCap = bytes + (long) TOKENS_PER_MESSAGE * (prompt.messages().size() + 1);
		long tokens = estimated + prompt.maxOutputTokens();
		Quota.Amount amount = new Quota.Amount(1, tokens, cost(tokens));
		try {
			return reserveOnce(function, account, amount, estimated, inputCap);
		} catch (DataIntegrityViolationException createdByAnother) {
			// Dos primeros pedidos a la vez: el contador ya existe.
			return reserveOnce(function, account, amount, estimated, inputCap);
		}
	}

	private Reservation reserveOnce(AiFunction function, UUID account, Quota.Amount amount, long estimated,
			long inputCap) {
		return transaction.execute(status -> {
			LocalDate day = dayOf(clock.instant());
			QuotaCounter organization;
			QuotaCounter user;
			Instant now;
			while (true) {
				organization = counters.lockOrganization(day, clock.instant());
				user = counters.lockUser(day, account, clock.instant());
				// La hora, después del último bloqueo: la espera puede haber cruzado la medianoche.
				now = clock.instant();
				if (dayOf(now).equals(day)) {
					break;
				}
				day = dayOf(now);
			}
			// Apagada, la excepción deshace también los contadores que se hayan creado.
			AiOrgSettings.Limits limits = enabledLimits(function);
			// Si el segundo no entra, la excepción deshace también el primero.
			if (!organization.reserve(amount, new Quota.Limits(limits.orgDailyCalls(), limits.orgDailyTokens(),
					limits.orgDailyCostUsd()), now)
					|| !user.reserve(amount, new Quota.Limits(limits.userDailyCalls(), limits.userDailyTokens(), null),
							now)) {
				Instant tomorrow = dayOf(now).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
				throw quotaExceeded("Se llegó al tope de uso de IA de hoy.", Duration.between(now, tomorrow));
			}
			return new Reservation(now, day, amount, estimated, inputCap);
		});
	}

	/** Los topes de la organización del hilo, dentro de los techos; sin fila o apagada, {@code ai-disabled}. */
	private AiOrgSettings.Limits enabledLimits(AiFunction function) {
		AiOrgSettings own = settings.findFirstBy().orElse(null);
		if (own == null || !own.enabled() || function == AiFunction.TUTOR && !own.tutorEnabled()) {
			throw new ProblemException(AiProblem.AI_DISABLED, "La IA está apagada en esta organización.");
		}
		return own.limits().cappedAt(installation.ceilings());
	}

	private static ProblemException quotaExceeded(String detail, Duration wait) {
		long seconds = Math.max(1, wait.plusNanos(999_999_999).toSeconds());
		return new ProblemException(AiProblem.AI_QUOTA_EXCEEDED, detail, Map.of("retryAfterSeconds", seconds));
	}

	/** Con plazo, reintentos y cortacircuitos. Corre sin transacción y no lanza por una falla del proveedor. */
	private Call call(ModelPrompt prompt, Duration timeout) {
		Optional<Breaker.Permit> permit = breaker.tryAcquire();
		if (permit.isEmpty()) {
			return new Call(UsageRecord.Outcome.UNAVAILABLE, null, 0, null, null, 0);
		}
		RetryPolicy retry = installation.retryPolicy();
		long start = System.nanoTime();
		long deadline = start + timeout.toNanos();
		int attempts = 0;
		FailureKind failure;
		ModelAnswer answer = null;
		while (true) {
			attempts++;
			try {
				answer = provider.complete(prompt, Duration.ofNanos(deadline - System.nanoTime()));
				Optional<ReplyCleaner.Cleaned> reply = answer.text() == null ? Optional.empty()
						: ReplyCleaner.clean(answer.text());
				if (reply.isPresent()) {
					permit.get().success();
					return new Call(UsageRecord.Outcome.OK, null, attempts, reply.get(), answer, millisSince(start));
				}
				failure = FailureKind.EMPTY_REPLY;
			} catch (ProviderFailure failed) {
				failure = failed.kind();
				if (failure == FailureKind.NOT_CONFIGURED) {
					return new Call(UsageRecord.Outcome.UNAVAILABLE, failure, 0, null, null, millisSince(start));
				}
				if (retry.retries(failure, attempts, Duration.ofNanos(deadline - System.nanoTime()))
						&& waitFor(retry.backoff())) {
					continue;
				}
			} catch (RuntimeException bug) {
				// Solo la clase: el mensaje puede copiar la clave, el pedido o la respuesta.
				log.warn("El adaptador del proveedor lanzó {}", bug.getClass().getName());
				failure = FailureKind.INVALID_REPLY;
			}
			// Lo que fue culpa del pedido no le corta la IA a las demás.
			if (failure == FailureKind.HTTP_REJECTED || failure == FailureKind.EMPTY_REPLY) {
				permit.get().neutral();
			} else {
				permit.get().failure();
			}
			log.info("Falló un pedido a la IA: {} tras {} intento(s)", failure, attempts);
			return new Call(UsageRecord.Outcome.FAILED, failure, attempts, null, answer, millisSince(start));
		}
	}

	private static boolean waitFor(Duration backoff) {
		try {
			Thread.sleep(backoff);
			return true;
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			return false;
		}
	}

	private static long millisSince(long start) {
		return Duration.ofNanos(System.nanoTime() - start).toMillis();
	}

	private void settle(UUID account, AiRequest request, Reservation reservation, Call call) {
		boolean billable = call.reply() != null || call.answer() != null || call.failure() == FailureKind.TIMEOUT
				|| call.failure() == FailureKind.INVALID_REPLY;
		long input = billable ? inputTokens(reservation, call.answer()) : 0;
		long output = billable ? outputTokens(call.answer()) : 0;
		Quota.Amount charged = billable ? new Quota.Amount(1, input + output, cost(input + output))
				: Quota.Amount.ZERO;
		transaction.executeWithoutResult(status -> {
			QuotaCounter organization = counters.lockOrganization(reservation.day(), clock.instant());
			QuotaCounter user = counters.lockUser(reservation.day(), account, clock.instant());
			Instant now = clock.instant();
			if (billable) {
				organization.settle(reservation.amount(), charged, now);
			} else {
				organization.release(reservation.amount(), now);
			}
			if (call.reply() != null) {
				user.settle(reservation.amount(), charged, now);
			} else {
				user.release(reservation.amount(), now);
			}
			if (call.attempts() == 0) {
				return;
			}
			// Con la hora de la reserva: el consumo cae en el mismo día que sus contadores.
			usage.save(new UsageRecord(new UsageRecord.Entry(request.function().name(), account, call.outcome(),
					call.failure(), call.attempts(), Math.toIntExact(input), Math.toIntExact(output), charged.cost(),
					call.latencyMs(), provider.id(), installation.model()), reservation.at()));
		});
	}

	private static long inputTokens(Reservation reservation, ModelAnswer answer) {
		Integer reported = answer == null ? null : answer.inputTokens();
		return reported == null || reported <= 0 ? reservation.estimatedInput()
				: Math.min(reported, reservation.inputCap());
	}

	private long outputTokens(ModelAnswer answer) {
		int max = installation.maxOutputTokens();
		Integer reported = answer == null ? null : answer.outputTokens();
		if (reported == null || reported <= 0) {
			return max;
		}
		long bytes = answer.text() == null ? 0 : answer.text().getBytes(StandardCharsets.UTF_8).length;
		return Math.min(reported, Math.max(max, bytes));
	}

	private BigDecimal cost(long tokens) {
		return CostEstimate.of(tokens, installation.usdPer1kTokens());
	}

	private static LocalDate dayOf(Instant instant) {
		return LocalDate.ofInstant(instant, ZoneOffset.UTC);
	}
}
