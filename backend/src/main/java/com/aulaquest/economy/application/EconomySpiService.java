package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.CoinEntry;
import com.aulaquest.economy.domain.CoinEntryType;
import com.aulaquest.economy.domain.LedgerSource;
import com.aulaquest.economy.domain.LifeEntryType;
import com.aulaquest.economy.domain.LifeRecoveryRecord;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.economy.domain.port.LifeRecoveryRecords;
import com.aulaquest.economy.domain.rules.Coins;
import com.aulaquest.economy.spi.AccountView;
import com.aulaquest.economy.spi.AdjustmentReceipt;
import com.aulaquest.economy.spi.ChallengeSettlement;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.Charge;
import com.aulaquest.economy.spi.CoinReceipt;
import com.aulaquest.economy.spi.EconomyAccounts;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.ItemDelivery;
import com.aulaquest.economy.spi.ItemReceipt;
import com.aulaquest.economy.spi.LifeOutcome;
import com.aulaquest.economy.spi.LifeRecovery;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.economy.spi.LivesPurchase;
import com.aulaquest.economy.spi.LivesReceipt;
import com.aulaquest.economy.spi.RecoveryReceipt;
import com.aulaquest.economy.spi.ReleaseReceipt;
import com.aulaquest.economy.spi.SettlementAdjustment;
import com.aulaquest.economy.spi.SettlementReceipt;
import com.aulaquest.economy.spi.StakeReceipt;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que los demás módulos leen y mueven en {@code economy}. Todo movimiento asegura la cuenta
 * ({@link AccountOpener}) y pasa por el {@link Ledger}, con los mismos controles que los endpoints; cada
 * método solo puede escribir los tipos de asiento de su {@link LedgerSource}.
 */
@Service
public class EconomySpiService implements EconomyAccounts, EconomyLedger, ChallengeStakes {

	private final Accounts accounts;
	private final AccountOpener opener;
	private final Ledger ledger;
	private final LivesParameters parameters;
	private final LifeRecoveryRecords recoveries;
	private final Clock clock;

	public EconomySpiService(Accounts accounts, AccountOpener opener, Ledger ledger, LivesParameters parameters,
			LifeRecoveryRecords recoveries, Clock clock) {
		this.accounts = accounts;
		this.opener = opener;
		this.ledger = ledger;
		this.parameters = parameters;
		this.recoveries = recoveries;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<AccountView> find(UUID cohortId, UUID studentId) {
		requireOrganization();
		if (cohortId == null || studentId == null) {
			return Optional.empty();
		}
		int max = parameters.current().max();
		// Una proyección: la cuenta no queda cargada en la transacción de quien llama.
		return accounts.findSnapshotByCohortIdAndStudentId(cohortId, studentId).map(account -> new AccountView(
				account.getCohortId(), account.getStudentId(), account.getBalance(), account.getLives(),
				account.getReservedLives(), max, account.getStatus() == AccountStatus.OPEN));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public CoinReceipt charge(Charge charge) {
		requireOrganization();
		Objects.requireNonNull(charge, "Falta el cobro");
		required(charge.referenceId(), "la referencia");
		LedgerSource source = switch (required(charge.kind(), "el tipo de cobro")) {
			case PURCHASE -> LedgerSource.MARKET;
		};
		BigDecimal amount = amount(charge.amount(), false);
		String description = description(charge.description());
		UUID accountId = ensured(charge.cohortId(), charge.studentId());
		Ledger.CoinPosted posted = ledger.postCoins(source, accountId, CoinEntryType.PURCHASE_DEBIT, amount.negate(),
				charge.referenceId(), null, null, description, false);
		if (posted.repeated() && posted.entry().amount().negate().compareTo(amount) != 0) {
			throw new ProblemException(ProblemType.CONFLICT, "Esa referencia ya se cobró con otro monto.");
		}
		return new CoinReceipt(posted.entry().id(), posted.balance(), posted.repeated());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public LivesReceipt creditPurchasedLives(LivesPurchase purchase) {
		requireOrganization();
		Objects.requireNonNull(purchase, "Falta la compra");
		required(purchase.referenceId(), "la referencia");
		if (purchase.lives() < 1) {
			throw new IllegalArgumentException("Se compran 1 o más vidas: " + purchase.lives());
		}
		UUID accountId = ensured(purchase.cohortId(), purchase.studentId());
		Ledger.LifePosted posted = ledger.creditLives(LedgerSource.MARKET, accountId, LifeEntryType.PURCHASE_CREDIT,
				purchase.lives(), purchase.referenceId(), true, parameters.current().max());
		if (posted.repeated() && posted.entry().quantity() != purchase.lives()) {
			throw new ProblemException(ProblemType.CONFLICT, "Esa referencia ya acreditó otra cantidad de vidas.");
		}
		return new LivesReceipt(posted.entry().id(), posted.lives(), posted.repeated());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public ItemReceipt deliverItem(ItemDelivery delivery) {
		requireOrganization();
		Objects.requireNonNull(delivery, "Falta la entrega");
		required(delivery.orderId(), "la orden");
		UUID accountId = ensured(delivery.cohortId(), delivery.studentId());
		Ledger.ItemDelivered delivered = ledger.deliver(accountId, delivery);
		return new ItemReceipt(delivered.item().id(), delivered.repeated());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public StakeReceipt stakeLife(LifeStake stake) {
		requireOrganization();
		Objects.requireNonNull(stake, "Falta la reserva");
		required(stake.attemptId(), "el intento");
		UUID accountId = ensured(stake.cohortId(), stake.studentId());
		Ledger.Staked staked = ledger.stake(accountId, stake.attemptId());
		return new StakeReceipt(staked.hold().id(), staked.account().lives(), staked.account().reservedLives(),
				staked.repeated());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public SettlementReceipt settle(ChallengeSettlement settlement) {
		requireOrganization();
		Objects.requireNonNull(settlement, "Falta la liquidación");
		required(settlement.attemptId(), "el intento");
		BigDecimal prize = settlement.coins() == null ? BigDecimal.ZERO : settlement.coins();
		if (prize.signum() < 0 || prize.stripTrailingZeros().scale() > Coins.SCALE) {
			throw new IllegalArgumentException("El premio es 0 o más, con hasta dos decimales: " + prize);
		}
		if (!settlement.passed() && prize.signum() > 0) {
			throw new IllegalArgumentException("Un intento desaprobado no tiene premio: " + prize);
		}
		String description = description(settlement.description());
		UUID accountId = ensured(settlement.cohortId(), settlement.studentId());
		Ledger.Settled settled = ledger.settle(accountId, settlement.attemptId(), settlement.passed(), prize,
				settlement.keepLife(), description);
		return new SettlementReceipt(settled.coinEntryId(), settled.lifeEntryId(), settled.balance(), settled.lives(),
				settled.lifeEntryId() != null, settled.repeated());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public AdjustmentReceipt adjust(SettlementAdjustment adjustment) {
		requireOrganization();
		Objects.requireNonNull(adjustment, "Falta el ajuste");
		required(adjustment.revisionId(), "la revisión");
		required(adjustment.attemptId(), "el intento");
		BigDecimal target = required(adjustment.targetCoins(), "lo que corresponde");
		if (target.signum() < 0 || target.stripTrailingZeros().scale() > Coins.SCALE
				|| target.compareTo(Coins.MAX_BALANCE) > 0) {
			throw new IllegalArgumentException("Lo que corresponde es 0 o más, con hasta dos decimales: " + target);
		}
		if (!adjustment.passed() && target.signum() > 0) {
			throw new IllegalArgumentException("A un intento desaprobado no le corresponden monedas: " + target);
		}
		boolean fits = switch (required(adjustment.lifeOutcome(), "qué pasa con la vida")) {
			// NOT_LOST vale en los dos: anular un intento que la había perdido la devuelve.
			case UNTOUCHED, NOT_LOST -> true;
			case LOST -> !adjustment.passed();
			// Uno de recuperación no mueve monedas.
			case RECOVERED -> adjustment.passed() && target.signum() == 0;
			case NOT_RECOVERED -> !adjustment.passed();
		};
		if (!fits) {
			throw new IllegalArgumentException("Ese resultado no puede dejar la vida en " + adjustment.lifeOutcome());
		}
		String description = description(adjustment.description());
		UUID accountId = ensured(adjustment.cohortId(), adjustment.studentId());
		Ledger.Adjusted adjusted = ledger.adjust(accountId, adjustment.revisionId(), adjustment.attemptId(),
				adjustment.passed(), target.setScale(Coins.SCALE), adjustment.lifeOutcome(), parameters.current().max(),
				description);
		return new AdjustmentReceipt(adjusted.coinsMoved(), adjusted.coinsKept(), adjusted.livesMoved(),
				adjusted.repeated());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public ReleaseReceipt releaseLife(UUID cohortId, UUID studentId, UUID attemptId) {
		requireOrganization();
		required(attemptId, "el intento");
		Optional<UUID> accountId = accounts.findIdByCohortIdAndStudentId(required(cohortId, "la cohorte"),
				required(studentId, "el alumno"));
		return new ReleaseReceipt(accountId.map(id -> ledger.release(id, attemptId)).orElse(false));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public RecoveryReceipt recoverLife(LifeRecovery recovery) {
		requireOrganization();
		Objects.requireNonNull(recovery, "Falta la recuperación");
		required(recovery.attemptId(), "el intento");
		UUID accountId = ensured(recovery.cohortId(), recovery.studentId());
		// La constancia se lee y se escribe con la cuenta bloqueada (releída): dos llamadas del mismo intento en la
		// misma cuenta esperan una a la otra, y la segunda ve la constancia de la primera.
		ledger.lock(accountId);
		if (ledger.adjustedElsewhere(accountId, recovery.attemptId())) {
			throw new ProblemException(ProblemType.CONFLICT, "El intento " + recovery.attemptId()
					+ " ya se ajustó en otra cuenta.");
		}
		Optional<LifeRecoveryRecord> before = recoveries.findByAttemptId(recovery.attemptId());
		if (before.isPresent()) {
			if (!before.get().accountId().equals(accountId)) {
				throw new ProblemException(ProblemType.CONFLICT, "El intento " + recovery.attemptId()
						+ " ya recuperó en otra cuenta.");
			}
			UUID entryId = before.get().lifeEntryId();
			return new RecoveryReceipt(entryId, before.get().livesAfter(), entryId != null, true);
		}
		Ledger.LifePosted posted = ledger.creditLives(LedgerSource.RECOVERY, accountId, LifeEntryType.RECOVERY_CREDIT, 1,
				recovery.attemptId(), false, parameters.current().max());
		UUID entryId = posted.entry() == null ? null : posted.entry().id();
		recoveries.saveAndFlush(new LifeRecoveryRecord(accountId, recovery.attemptId(), entryId, posted.lives(),
				clock.instant().truncatedTo(ChronoUnit.MICROS)));
		return new RecoveryReceipt(entryId, posted.lives(), entryId != null, posted.repeated());
	}

	/** La cuenta asegurada: si no existe y el alumno no cursa, 404. Solo el id: el {@code Ledger} la bloquea. */
	private UUID ensured(UUID cohortId, UUID studentId) {
		required(cohortId, "la cohorte");
		required(studentId, "el alumno");
		if (!opener.ensure(cohortId, studentId, null)) {
			throw Ledger.noAccount();
		}
		return accounts.findIdByCohortIdAndStudentId(cohortId, studentId).orElseThrow(Ledger::noAccount);
	}

	private static BigDecimal amount(BigDecimal value, boolean zeroAllowed) {
		if (value == null || value.signum() < 0 || (!zeroAllowed && value.signum() == 0)
				|| value.stripTrailingZeros().scale() > Coins.SCALE || value.compareTo(Coins.MAX_BALANCE) > 0) {
			throw new IllegalArgumentException("Un monto es positivo, con hasta dos decimales y hasta el saldo máximo: " + value);
		}
		return value.setScale(Coins.SCALE);
	}

	/** Hasta 100 caracteres, sin los espacios de las puntas; vacío es sin descripción. */
	private static String description(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}
		String trimmed = text.strip();
		if (trimmed.codePointCount(0, trimmed.length()) > CoinEntry.MAX_DESCRIPTION) {
			throw new IllegalArgumentException("La descripción tiene como mucho 100 caracteres");
		}
		return trimmed;
	}

	private static <T> T required(T value, String what) {
		if (value == null) {
			throw new IllegalArgumentException("Falta " + what);
		}
		return value;
	}

	private static void requireOrganization() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se usa economy");
		}
	}
}
