package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.AdjustmentRecord;
import com.aulaquest.economy.domain.CoinEntry;
import com.aulaquest.economy.domain.CoinEntryType;
import com.aulaquest.economy.domain.HoldReleaseReason;
import com.aulaquest.economy.domain.HoldStatus;
import com.aulaquest.economy.domain.Item;
import com.aulaquest.economy.domain.LedgerSource;
import com.aulaquest.economy.domain.LifeEntry;
import com.aulaquest.economy.domain.LifeEntryType;
import com.aulaquest.economy.domain.LifeHold;
import com.aulaquest.economy.domain.LifeRecoveryRecord;
import com.aulaquest.economy.domain.Settlement;
import com.aulaquest.economy.domain.port.AccountLocks;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.economy.domain.port.AdjustmentRecords;
import com.aulaquest.economy.domain.port.CoinEntries;
import com.aulaquest.economy.domain.port.Items;
import com.aulaquest.economy.domain.port.LifeEntries;
import com.aulaquest.economy.domain.port.LifeHolds;
import com.aulaquest.economy.domain.port.LifeRecoveryRecords;
import com.aulaquest.economy.domain.port.Settlements;
import com.aulaquest.economy.domain.rules.Coins;
import com.aulaquest.economy.domain.rules.LivesCap;
import com.aulaquest.economy.spi.ItemDelivery;
import com.aulaquest.economy.spi.LifeOutcome;
import com.aulaquest.economy.spi.event.CoinsMoved;
import com.aulaquest.economy.spi.event.LivesExhausted;
import com.aulaquest.economy.spi.event.LivesMoved;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * El único punto que cambia una cuenta: escribe los asientos de los dos libros, el saldo, las vidas,
 * las reservas, el estado y el inventario. Lo usan los endpoints, el {@code spi} y los oyentes, siempre
 * dentro de una transacción.
 *
 * <p>Cada operación bloquea la fila de la cuenta ({@code SELECT … FOR UPDATE}) y recién después toma
 * la hora y lee el saldo: dos movimientos a la vez sobre la misma cuenta se esperan y el segundo ve lo
 * que dejó el primero. Después revisa, en este orden: que el tipo de asiento esté en la lista de quien
 * lo pide ({@link LedgerSource}), que la referencia no se haya usado (si se usó, devuelve ese asiento y
 * no mueve nada), que la cuenta esté abierta, y que el saldo quede entre 0 y el máximo y las vidas
 * entre las reservadas y el máximo.
 *
 * <p>El bloqueo relee la fila ({@link AccountLocks}): una cuenta ya cargada en la transacción de quien
 * llama no se queda con lo que tenía antes de esperar.
 */
@Component
class Ledger {

	private final Accounts accounts;
	private final AccountLocks locks;
	private final CoinEntries coins;
	private final LifeEntries lives;
	private final LifeHolds holds;
	private final Settlements settlements;
	private final Items items;
	private final AdjustmentRecords adjustments;
	private final LifeRecoveryRecords recoveries;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	Ledger(Accounts accounts, AccountLocks locks, CoinEntries coins, LifeEntries lives, LifeHolds holds,
			Settlements settlements, Items items, AdjustmentRecords adjustments, LifeRecoveryRecords recoveries,
			ApplicationEventPublisher events, Clock clock) {
		this.accounts = accounts;
		this.locks = locks;
		this.coins = coins;
		this.lives = lives;
		this.holds = holds;
		this.settlements = settlements;
		this.items = items;
		this.adjustments = adjustments;
		this.recoveries = recoveries;
		this.events = events;
		this.clock = clock;
	}

	/** La cuenta, bloqueada hasta el final de la transacción y releída después del bloqueo. */
	Account lock(UUID accountId) {
		return locks.lock(accountId).orElseThrow(Ledger::noAccount);
	}

	/** La del alumno en la cohorte, bloqueada como la anterior, si existe. */
	Optional<Account> lockIfPresent(UUID cohortId, UUID studentId) {
		return locks.lock(cohortId, studentId);
	}

	/** Varias, bloqueadas en orden de id: dos ajustes cruzados sobre los mismos alumnos no se traban. */
	Map<UUID, Account> lockAll(Collection<UUID> accountIds) {
		Map<UUID, Account> locked = new LinkedHashMap<>();
		accountIds.stream().distinct().sorted().forEach(id -> locked.put(id, lock(id)));
		return locked;
	}

	/** Una cuenta nueva, con sus vidas iniciales como primer asiento. Choca contra el único si ya existe. */
	Account open(UUID cohortId, UUID studentId, UUID enrollmentId, int initialLives) {
		Instant now = now();
		Account account = accounts.saveAndFlush(new Account(cohortId, studentId, enrollmentId, now));
		if (initialLives > 0) {
			writeLives(account, LedgerSource.ACCOUNTS, LifeEntryType.INITIAL_CREDIT, initialLives, account.id(), now);
		}
		return account;
	}

	/** Reabre una cuenta cerrada por retiro, con lo que tenía y sin asiento. */
	boolean reopen(Account locked, UUID enrollmentId) {
		return locked.reopen(enrollmentId, now());
	}

	/** Cierra la cuenta y libera sus vidas en juego. */
	boolean close(Account locked, AccountStatus reason) {
		Instant now = now();
		boolean changed = locked.close(reason, now);
		for (LifeHold hold : holds.findByAccountIdAndStatus(locked.id(), HoldStatus.PENDING)) {
			hold.release(HoldReleaseReason.ACCOUNT_CLOSED, now);
			locked.releaseLife(now);
			holds.saveAndFlush(hold);
		}
		return changed;
	}

	/**
	 * Un asiento de monedas.
	 *
	 * @param amount con signo
	 * @param upToMax si el crédito se corta en el saldo máximo (el premio de un desafío) en vez de
	 *     rechazarse con {@code balance-limit}
	 */
	CoinPosted postCoins(LedgerSource source, UUID accountId, CoinEntryType type, BigDecimal amount, UUID referenceId,
			UUID reversalOf, UUID actorId, String description, boolean upToMax) {
		if (!source.allows(type)) {
			throw new IllegalArgumentException(source + " no puede escribir " + type);
		}
		if (amount.signum() == 0 || amount.stripTrailingZeros().scale() > Coins.SCALE) {
			throw new IllegalArgumentException("Un asiento mueve un monto distinto de 0 con hasta dos decimales: " + amount);
		}
		Account account = lock(accountId);
		Instant now = now();
		Optional<CoinEntry> existing = coins.findByAccountIdAndTypeAndReferenceId(accountId, type, referenceId);
		if (existing.isPresent()) {
			return new CoinPosted(existing.get(), existing.get().balanceAfter(), true);
		}
		requireOpen(account);
		BigDecimal move = amount;
		BigDecimal after = account.balance().add(move);
		if (after.signum() < 0) {
			throw new ProblemException(ProblemType.INSUFFICIENT_FUNDS,
					"El saldo es " + account.balance().toPlainString() + ": no alcanza para " + amount.negate().toPlainString() + ".");
		}
		if (after.compareTo(Coins.MAX_BALANCE) > 0) {
			if (!upToMax) {
				throw new ProblemException(ProblemType.BALANCE_LIMIT,
						"El saldo pasaría el máximo de " + Coins.MAX_BALANCE.toPlainString() + ".");
			}
			move = Coins.room(account.balance());
			if (move.signum() == 0) {
				return new CoinPosted(null, account.balance(), false);
			}
		}
		BigDecimal balance = account.moveCoins(move, now);
		CoinEntry entry = coins.saveAndFlush(
				new CoinEntry(accountId, type, move, balance, referenceId, reversalOf, actorId, description, now));
		events.publishEvent(new CoinsMoved(organization(), account.cohortId(), account.studentId(), entry.id(),
				type.name(), move, balance, actorId, now));
		return new CoinPosted(entry, balance, false);
	}

	/**
	 * Vidas que se suman. En una compra entran todas o ninguna ({@code life-cap-reached}); si no, se
	 * cortan en el máximo.
	 */
	LifePosted creditLives(LedgerSource source, UUID accountId, LifeEntryType type, int quantity, UUID referenceId,
			boolean purchase, int maxLives) {
		if (!source.allows(type)) {
			throw new IllegalArgumentException(source + " no puede escribir " + type);
		}
		if (quantity < 1) {
			throw new IllegalArgumentException("Se suman 1 o más vidas: " + quantity);
		}
		Account account = lock(accountId);
		Instant now = now();
		Optional<LifeEntry> existing = lives.findByAccountIdAndTypeAndReferenceId(accountId, type, referenceId);
		if (existing.isPresent()) {
			return new LifePosted(existing.get(), existing.get().livesAfter(), true);
		}
		requireOpen(account);
		if (purchase && !LivesCap.purchaseFits(account.lives(), quantity, maxLives)) {
			throw new ProblemException(ProblemType.LIFE_CAP_REACHED, "Tiene " + account.lives() + " vidas de "
					+ maxLives + ": no entran " + quantity + " más.");
		}
		int fitting = LivesCap.fitting(account.lives(), quantity, maxLives);
		if (fitting == 0) {
			return new LifePosted(null, account.lives(), false);
		}
		LifeEntry entry = writeLives(account, source, type, fitting, referenceId, now);
		return new LifePosted(entry, entry.livesAfter(), false);
	}

	/** Entrega un ítem, una vez por orden. */
	ItemDelivered deliver(UUID accountId, ItemDelivery delivery) {
		Account account = lock(accountId);
		Instant now = now();
		Optional<Item> existing = items.findByAccountIdAndOrderId(accountId, delivery.orderId());
		if (existing.isPresent()) {
			return new ItemDelivered(existing.get(), true);
		}
		requireOpen(account);
		Item item = items.saveAndFlush(new Item(accountId, delivery.orderId(), delivery.kind(), delivery.name(),
				delivery.uses(), delivery.durationMinutes(), delivery.multiplier(), delivery.scope(),
				delivery.usableInExams(), delivery.consumptionRule(), now));
		return new ItemDelivered(item, false);
	}

	/** Pone una vida en juego en el intento, sin asiento. La misma reserva otra vez devuelve la que hay. */
	Staked stake(UUID accountId, UUID attemptId) {
		Account account = lock(accountId);
		Instant now = now();
		Optional<LifeHold> existing = holdOf(accountId, attemptId);
		if (existing.isPresent()) {
			return new Staked(existing.get(), account, true);
		}
		requireOpen(account);
		if (account.availableLives() < 1) {
			throw new ProblemException(ProblemType.NO_LIVES_LEFT, "No le quedan vidas disponibles para poner en juego.");
		}
		account.reserveLife(now);
		LifeHold hold = holds.saveAndFlush(new LifeHold(accountId, attemptId, now));
		return new Staked(hold, account, false);
	}

	/**
	 * Cierra el intento, una sola vez: cada liquidación deja su constancia ({@link Settlement}), aunque
	 * no mueva nada (desaprobado sin vida en juego, aprobado sin premio o con el saldo en el máximo). La
	 * segunda la encuentra y devuelve lo mismo sin mover nada, sea cual sea el resultado que traiga.
	 */
	Settled settle(UUID accountId, UUID attemptId, boolean passed, BigDecimal prize, boolean keepLife,
			String description) {
		Account account = lock(accountId);
		Instant now = now();
		requireSameAccount(accountId, attemptId);
		Optional<Settlement> before = settlements.findByAttemptId(attemptId);
		if (before.isPresent()) {
			return new Settled(before.get().coinEntryId(), before.get().lifeEntryId(), account.balance(),
					account.lives(), true);
		}
		Optional<LifeHold> hold = holdOf(accountId, attemptId);
		requireOpen(account);
		UUID coinEntry = null;
		UUID lifeEntry = null;
		if (passed) {
			hold.filter(LifeHold::isPending).ifPresent(pending -> {
				pending.release(HoldReleaseReason.PASSED, now);
				account.releaseLife(now);
				holds.saveAndFlush(pending);
			});
			if (prize.signum() > 0) {
				CoinEntry entry = postCoins(LedgerSource.CHALLENGES, accountId, CoinEntryType.CHALLENGE_CREDIT, prize,
						attemptId, null, null, description, true).entry();
				coinEntry = entry == null ? null : entry.id();
			}
		} else if (keepLife) {
			hold.filter(LifeHold::isPending).ifPresent(pending -> {
				pending.release(HoldReleaseReason.ALREADY_PASSED, now);
				account.releaseLife(now);
				holds.saveAndFlush(pending);
			});
		} else if (hold.isPresent() && hold.get().isPending()) {
			int after = account.loseReservedLife(now);
			LifeEntry entry = lives.saveAndFlush(
					new LifeEntry(accountId, LifeEntryType.CHALLENGE_DEBIT, -1, after, attemptId, now));
			hold.get().commit(entry.id(), now);
			holds.saveAndFlush(hold.get());
			publishLives(account, entry, now);
			lifeEntry = entry.id();
		}
		settlements.saveAndFlush(new Settlement(accountId, attemptId, passed, coinEntry, lifeEntry, now));
		return new Settled(coinEntry, lifeEntry, account.balance(), account.lives(), false);
	}

	/**
	 * Acomoda las monedas y la vida de un intento, una vez por revisión ({@code docs/specs/challenges-notas/spec.md}, "La
	 * cuenta de las monedas"): lo que corresponde ({@code target}) menos lo que el intento tiene pagado, que sale
	 * de sus asientos. Aprobado nunca saca; desaprobado saca hasta donde alcance el saldo. Deja su constancia
	 * aunque no mueva nada; la repetida la devuelve, también con la cuenta cerrada, como {@link #settle}.
	 * La vida, según {@link #lifeMove}: un asiento de una, con la revisión de referencia.
	 *
	 * @param maxLives el máximo de {@code PAR-12}
	 */
	Adjusted adjust(UUID accountId, UUID revisionId, UUID attemptId, boolean passed, BigDecimal target,
			LifeOutcome lifeOutcome, int maxLives, String description) {
		Account account = lock(accountId);
		Instant now = now();
		Optional<AdjustmentRecord> before = adjustments.findByRevisionId(revisionId);
		if (before.isPresent()) {
			AdjustmentRecord done = before.get();
			if (!done.sameRequest(accountId, attemptId, passed, target, lifeOutcome.name())) {
				throw new ProblemException(ProblemType.CONFLICT, "Esa revisión ya se hizo con otros datos.");
			}
			return new Adjusted(done.coinsMoved(), done.coinsKept(), done.livesMoved(), true);
		}
		requireSameAccount(accountId, attemptId);
		requireOpen(account);
		BigDecimal paid = paidBy(accountId, attemptId);
		BigDecimal wanted = target.subtract(paid);
		BigDecimal move = passed ? wanted.max(BigDecimal.ZERO).min(Coins.room(account.balance()))
				: wanted.max(account.balance().negate());
		move = move.setScale(Coins.SCALE);
		UUID coinEntry = null;
		if (move.signum() != 0) {
			CoinEntryType type = move.signum() > 0 ? CoinEntryType.CHALLENGE_ADJUST_CREDIT
					: CoinEntryType.CHALLENGE_ADJUST_DEBIT;
			coinEntry = postCoins(LedgerSource.CHALLENGES, accountId, type, move, revisionId, null, null, description,
					false).entry().id();
		}
		BigDecimal kept = paid.add(move);
		int life = lifeMove(account, attemptId, lifeOutcome, maxLives);
		UUID lifeEntry = life == 0 ? null : writeLives(account, LedgerSource.CHALLENGES,
				life > 0 ? LifeEntryType.CHALLENGE_ADJUST_CREDIT : LifeEntryType.CHALLENGE_ADJUST_DEBIT, life, revisionId,
				now).id();
		adjustments.saveAndFlush(new AdjustmentRecord(revisionId, accountId, attemptId, passed, target,
				lifeOutcome.name(), move, kept, coinEntry, life, lifeEntry, now));
		return new Adjusted(move, kept, life, false);
	}

	/**
	 * La vida que hay que mover para dejar el intento como pide {@code outcome}: nunca queda en más de una perdida
	 * ni en más de una dada. Sacar solo si hay una sin poner en juego, y dar solo por debajo del máximo: si no,
	 * 0, y no es un error.
	 *
	 * <p>En uno normal sale de su reserva: liberada por aprobar ({@code PASSED}) no perdió nada, cumplida
	 * ({@code COMMITTED}) perdió una; sin reserva, pendiente, o liberada por cancelar, por cerrar la cuenta o
	 * porque el desafío ya estaba aprobado, no se toca. En uno de recuperación, de si devolvió una. En los dos se
	 * suma lo que ya movieron sus ajustes.
	 */
	private int lifeMove(Account account, UUID attemptId, LifeOutcome outcome, int maxLives) {
		return switch (outcome) {
			case UNTOUCHED -> 0;
			case LOST, NOT_LOST -> {
				Optional<LifeHold> hold = holdOf(account.id(), attemptId).filter(h -> h.status() == HoldStatus.COMMITTED
						|| h.releaseReason() == HoldReleaseReason.PASSED);
				if (hold.isEmpty()) {
					yield 0;
				}
				int lives = (hold.get().status() == HoldStatus.COMMITTED ? -1 : 0) + adjustedLives(attemptId);
				yield outcome == LifeOutcome.LOST ? take(account, lives == 0) : give(account, lives < 0, maxLives);
			}
			case RECOVERED, NOT_RECOVERED -> {
				int recovered = recoveries.findByAttemptId(attemptId)
						.filter(r -> r.accountId().equals(account.id()) && r.lifeEntryId() != null).isPresent() ? 1 : 0;
				int lives = recovered + adjustedLives(attemptId);
				yield outcome == LifeOutcome.RECOVERED ? give(account, lives == 0, maxLives) : take(account, lives > 0);
			}
		};
	}

	private int adjustedLives(UUID attemptId) {
		return adjustments.findByAttemptId(attemptId).stream().mapToInt(AdjustmentRecord::livesMoved).sum();
	}

	private static int give(Account account, boolean due, int maxLives) {
		return due && account.lives() < maxLives ? 1 : 0;
	}

	private static int take(Account account, boolean due) {
		return due && account.availableLives() > 0 ? -1 : 0;
	}

	/** Si algún ajuste del intento se hizo sobre otra cuenta. */
	boolean adjustedElsewhere(UUID accountId, UUID attemptId) {
		return adjustments.findByAttemptId(attemptId).stream().anyMatch(a -> !a.accountId().equals(accountId));
	}

	/**
	 * Un intento es de una sola cuenta: lo pagado se suma por intento, así que liquidarlo o ajustarlo en otra
	 * pagaría de más. Se mira con la cuenta bloqueada, antes de mover algo.
	 */
	private void requireSameAccount(UUID accountId, UUID attemptId) {
		if (settlements.findByAttemptId(attemptId).filter(s -> !s.accountId().equals(accountId)).isPresent()
				|| recoveries.findByAttemptId(attemptId).filter(r -> !r.accountId().equals(accountId)).isPresent()
				|| adjustedElsewhere(accountId, attemptId)) {
			throw new IllegalArgumentException("El intento " + attemptId + " tiene movimientos en otra cuenta");
		}
	}

	/** Lo que el intento tiene pagado: su premio y lo que sumaron o sacaron los ajustes anteriores. */
	private BigDecimal paidBy(UUID accountId, UUID attemptId) {
		BigDecimal prize = coins.findByAccountIdAndTypeAndReferenceId(accountId, CoinEntryType.CHALLENGE_CREDIT,
				attemptId).map(CoinEntry::amount).orElse(BigDecimal.ZERO);
		return adjustments.findByAttemptId(attemptId).stream().map(AdjustmentRecord::coinsMoved)
				.reduce(prize, BigDecimal::add).setScale(Coins.SCALE);
	}

	/** Libera la reserva pendiente del intento, sin asiento, aunque la cuenta esté cerrada. */
	boolean release(UUID accountId, UUID attemptId) {
		Account account = lock(accountId);
		Instant now = now();
		Optional<LifeHold> hold = holdOf(accountId, attemptId).filter(LifeHold::isPending);
		if (hold.isEmpty()) {
			return false;
		}
		hold.get().release(HoldReleaseReason.CANCELLED, now);
		account.releaseLife(now);
		holds.saveAndFlush(hold.get());
		return true;
	}

	private Optional<LifeHold> holdOf(UUID accountId, UUID attemptId) {
		Optional<LifeHold> hold = holds.findByAttemptId(attemptId);
		if (hold.isPresent() && !hold.get().accountId().equals(accountId)) {
			throw new IllegalArgumentException("El intento " + attemptId + " tiene su reserva en otra cuenta");
		}
		return hold;
	}

	private LifeEntry writeLives(Account account, LedgerSource source, LifeEntryType type, int quantity, UUID referenceId,
			Instant now) {
		if (!source.allows(type)) {
			throw new IllegalArgumentException(source + " no puede escribir " + type);
		}
		int after = account.moveLives(quantity, now);
		LifeEntry entry = lives.saveAndFlush(new LifeEntry(account.id(), type, quantity, after, referenceId, now));
		publishLives(account, entry, now);
		return entry;
	}

	private void publishLives(Account account, LifeEntry entry, Instant now) {
		events.publishEvent(new LivesMoved(organization(), account.cohortId(), account.studentId(), entry.id(),
				entry.type().name(), entry.quantity(), entry.livesAfter(), now));
		if (entry.livesAfter() == 0) {
			events.publishEvent(new LivesExhausted(organization(), account.cohortId(), account.studentId(), entry.id(), now));
		}
	}

	private static void requireOpen(Account account) {
		if (!account.isOpen()) {
			throw new ProblemException(ProblemType.ACCOUNT_CLOSED,
					account.status() == AccountStatus.ARCHIVED ? "La cohorte está archivada: la cuenta no admite movimientos."
							: "El alumno fue retirado de la cohorte: la cuenta no admite movimientos.");
		}
	}

	private static UUID organization() {
		return TenantScope.current().orElseThrow(() -> new IllegalStateException("Sin organización en el hilo"));
	}

	/** En microsegundos, que es lo que guarda PostgreSQL. Se toma siempre después del bloqueo. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	static ProblemException noAccount() {
		return new ProblemException(ProblemType.NOT_FOUND, "El alumno no tiene cuenta en esa cohorte.");
	}

	/** @param entry {@code null} si no hizo falta asiento (un premio con el saldo ya en el máximo) */
	record CoinPosted(CoinEntry entry, BigDecimal balance, boolean repeated) {
	}

	/** @param entry {@code null} si no entró ninguna */
	record LifePosted(LifeEntry entry, int lives, boolean repeated) {
	}

	record ItemDelivered(Item item, boolean repeated) {
	}

	record Staked(LifeHold hold, Account account, boolean repeated) {
	}

	record Adjusted(BigDecimal coinsMoved, BigDecimal coinsKept, int livesMoved, boolean repeated) {
	}

	/**
	 * @param coinEntryId el premio, si dejó asiento
	 * @param lifeEntryId la vida perdida, si había una en juego
	 */
	record Settled(UUID coinEntryId, UUID lifeEntryId, BigDecimal balance, int lives, boolean repeated) {
	}
}
