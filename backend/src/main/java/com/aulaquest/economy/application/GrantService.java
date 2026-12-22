package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.CoinEntry;
import com.aulaquest.economy.domain.CoinEntryType;
import com.aulaquest.economy.domain.CoinGrant;
import com.aulaquest.economy.domain.EconomyAccess;
import com.aulaquest.economy.domain.LedgerSource;
import com.aulaquest.economy.domain.SkipReason;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.economy.domain.port.CoinEntries;
import com.aulaquest.economy.domain.port.CoinGrants;
import com.aulaquest.economy.domain.rules.Coins;
import com.aulaquest.economy.domain.rules.GrantConcept;
import com.aulaquest.economy.domain.rules.GrantConcepts;
import com.aulaquest.economy.domain.rules.GrantLimits;
import com.aulaquest.economy.domain.rules.GrantOperation;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El ajuste manual de monedas del docente y su anulación, como el viejo
 * ({@code acc/services/impl/coins/CoinGrantWriter.java}, {@code CoinGrantVoider.java}), todo por el
 * {@link Ledger}.
 */
@Service
public class GrantService {

	/** El texto de una anulación sin motivo ({@code acc/services/impl/coins/CoinGrantVoider.java:45}). */
	static final String DEFAULT_VOID_REASON = "Anulación de un ajuste manual";
	private static final Set<CoinEntryType> GRANT_TYPES = Set.of(CoinEntryType.MANUAL_GRANT_CREDIT,
			CoinEntryType.MANUAL_GRANT_DEBIT);

	private final CoinGrants grants;
	private final Accounts accounts;
	private final CoinEntries coins;
	private final Ledger ledger;
	private final EconomyGuard guard;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public GrantService(CoinGrants grants, Accounts accounts, CoinEntries coins, Ledger ledger, EconomyGuard guard,
			Clock clock, PlatformTransactionManager transactions) {
		this.grants = grants;
		this.accounts = accounts;
		this.coins = coins;
		this.ledger = ledger;
		this.guard = guard;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Transactional(readOnly = true)
	public List<ConceptLine> concepts(AuthenticatedUser user, UUID cohortId) {
		guard.require(cohortId, user, EconomyAccess::canGrant);
		return Arrays.stream(GrantConcept.values()).map(concept -> new ConceptLine(concept.name(), concept.label(),
				concept.operations().stream().map(Enum::name).toList())).toList();
	}

	/**
	 * Da o quita monedas a cada alumno por separado. Quien lo hace no se lo da a sí mismo; una cuenta
	 * cerrada o que no existe, y quitar más de lo que tiene, se saltean; si nadie lo recibe, 409. Si un
	 * saldo pasaría el máximo, no se aplica a nadie ({@code balance-limit}). Las cuentas se bloquean en
	 * orden de id. El mismo {@code grantId} con los mismos datos devuelve lo mismo; con otros, 409.
	 */
	public GrantResult grant(AuthenticatedUser user, UUID cohortId, GrantInput input) {
		Checked checked = check(cohortId, input);
		try {
			return transaction.execute(tx -> apply(user, cohortId, checked));
		} catch (DataIntegrityViolationException sameIdAtOnce) {
			if (!UniqueKeys.violated(sameIdAtOnce, "economy_coin_grant_pkey")) {
				throw sameIdAtOnce;
			}
			// Otro pedido con el mismo id confirmó primero: se responde lo que dejó.
			return transaction.execute(tx -> {
				guard.require(cohortId, user, EconomyAccess::canGrant);
				return grants.findById(checked.grantId()).map(found -> replay(found, checked))
						.orElseThrow(() -> new ProblemException(ProblemType.CONFLICT, "Ese id de ajuste ya se usó."));
			});
		}
	}

	private GrantResult apply(AuthenticatedUser user, UUID cohortId, Checked checked) {
		EconomyGuard.Guarded guarded = guard.require(cohortId, user, EconomyAccess::canGrant);
		Optional<CoinGrant> existing = grants.findById(checked.grantId());
		if (existing.isPresent()) {
			return replay(existing.get(), checked);
		}
		if (guarded.cohort().status() == CohortStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: sus cuentas no cambian.");
		}
		Map<UUID, UUID> accountOf = accounts.findKeysByCohortIdAndStudentIdIn(cohortId, checked.students()).stream()
				.collect(Collectors.toMap(Accounts.AccountKey::getStudentId, Accounts.AccountKey::getId));
		Map<UUID, Account> locked = ledger.lockAll(accountOf.values());
		// El ajuste, con la hora de después de bloquear las cuentas: si esperó otro movimiento, no queda con una
		// hora anterior. Siempre es un INSERT (CoinGrant es Persistable), nunca un merge: el mismo id a la vez
		// choca acá contra la clave del ajuste, aunque el otro ya haya confirmado mientras este esperaba las
		// cuentas, y grant() responde con lo que quedó (MismoAjusteALaVezIT).
		CoinGrant grant = grants.saveAndFlush(new CoinGrant(checked.grantId(), cohortId, checked.operation(),
				checked.amount(), checked.concept(), checked.reason(), checked.hash(), user.accountId(),
				clock.instant().truncatedTo(ChronoUnit.MICROS)));

		Map<UUID, SkipReason> skipped = new LinkedHashMap<>();
		List<UUID> receiving = new ArrayList<>();
		for (UUID student : checked.students()) {
			Account account = Optional.ofNullable(accountOf.get(student)).map(locked::get).orElse(null);
			Optional<SkipReason> skip = skipReason(student, account, user, checked);
			if (skip.isPresent()) {
				skipped.put(student, skip.get());
			} else {
				receiving.add(student);
			}
		}
		if (receiving.isEmpty()) {
			throw new ProblemException(ProblemType.CONFLICT, "Ningún alumno recibió el ajuste.", Map.of("skipped",
					skipped.entrySet().stream().map(e -> Map.of("studentId", e.getKey().toString(), "reason",
							e.getValue().name())).toList()));
		}
		CoinEntryType type = checked.operation() == GrantOperation.CREDIT ? CoinEntryType.MANUAL_GRANT_CREDIT
				: CoinEntryType.MANUAL_GRANT_DEBIT;
		BigDecimal signed = checked.operation() == GrantOperation.CREDIT ? checked.amount() : checked.amount().negate();
		List<GrantResult.Applied> applied = new ArrayList<>();
		for (UUID student : receiving) {
			Ledger.CoinPosted posted = ledger.postCoins(LedgerSource.GRANTS, accountOf.get(student), type, signed,
					grant.id(), null, user.accountId(), checked.description(), false);
			applied.add(new GrantResult.Applied(student, posted.entry().id(), posted.balance()));
		}
		grant.skipped(skipped);
		grants.saveAndFlush(grant);
		return result(grant, applied, skipped, false);
	}

	/** Por qué no se le aplica, con la cuenta ya bloqueada. Un saldo que pasaría el máximo frena todo el ajuste. */
	private static Optional<SkipReason> skipReason(UUID student, Account account, AuthenticatedUser user, Checked checked) {
		if (student.equals(user.accountId())) {
			return Optional.of(SkipReason.SELF_GRANT);
		}
		if (account == null) {
			return Optional.of(SkipReason.ACCOUNT_NOT_FOUND);
		}
		if (!account.isOpen()) {
			return Optional.of(SkipReason.ACCOUNT_CLOSED);
		}
		if (checked.operation() == GrantOperation.DEBIT && account.balance().compareTo(checked.amount()) < 0) {
			return Optional.of(SkipReason.INSUFFICIENT_FUNDS);
		}
		if (checked.operation() == GrantOperation.CREDIT
				&& account.balance().add(checked.amount()).compareTo(Coins.MAX_BALANCE) > 0) {
			throw new ProblemException(ProblemType.BALANCE_LIMIT, "El saldo de un alumno pasaría el máximo de "
					+ Coins.MAX_BALANCE.toPlainString() + ": no se aplicó a nadie.", Map.of("studentId", student.toString()));
		}
		return Optional.empty();
	}

	/** El mismo id otra vez: con los mismos datos devuelve lo que quedó; con otros, 409. */
	private GrantResult replay(CoinGrant grant, Checked checked) {
		if (!grant.sameRequest(checked.cohortId(), checked.hash())) {
			throw new ProblemException(ProblemType.CONFLICT, "Ese id de ajuste ya se usó con otros datos.");
		}
		List<CoinEntry> entries = coins.findByTypeInAndReferenceId(GRANT_TYPES, grant.id());
		Map<UUID, UUID> studentOf = entries.isEmpty() ? Map.of()
				: accounts.findKeysByIdIn(entries.stream().map(CoinEntry::accountId).toList()).stream()
						.collect(Collectors.toMap(Accounts.AccountKey::getId, Accounts.AccountKey::getStudentId));
		Map<UUID, CoinEntry> entryOf = entries.stream()
				.collect(Collectors.toMap(entry -> studentOf.get(entry.accountId()), Function.identity()));
		List<GrantResult.Applied> applied = checked.students().stream().filter(entryOf::containsKey)
				.map(student -> new GrantResult.Applied(student, entryOf.get(student).id(),
						entryOf.get(student).balanceAfter())).toList();
		return result(grant, applied, grant.skipped(), true);
	}

	private static GrantResult result(CoinGrant grant, List<GrantResult.Applied> applied, Map<UUID, SkipReason> skipped,
			boolean repeated) {
		return new GrantResult(grant.id(), grant.operation().name(), grant.amount(), grant.concept().name(), applied,
				skipped.entrySet().stream().map(e -> new GrantResult.Skipped(e.getKey(), e.getValue().name())).toList(),
				repeated);
	}

	/**
	 * Anula un asiento de ajuste con otro opuesto que apunta a él. No toma monedas ya gastadas
	 * ({@code insufficient-funds}); un asiento se anula una vez. El docente anula los suyos; el
	 * administrador, cualquiera. El mismo {@code voidId} otra vez devuelve la misma anulación; uno nuevo
	 * sobre una cohorte archivada, 409.
	 */
	public VoidResult voidEntry(AuthenticatedUser user, UUID cohortId, UUID entryId, UUID voidId, String rawReason) {
		if (voidId == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el id de la anulación.");
		}
		String reason = GrantConcepts.optional(rawReason, "El motivo");
		return transaction.execute(tx -> {
			EconomyGuard.Guarded guarded = guard.require(cohortId, user, EconomyAccess::canGrant);
			CoinEntry entry = coins.findById(entryId).filter(found -> GRANT_TYPES.contains(found.type()))
					.filter(found -> accounts.findCohortIdById(found.accountId()).filter(cohortId::equals).isPresent())
					.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese ajuste en la cohorte."));
			if (!guarded.access().canVoid(entry.actorId(), user.accountId())) {
				throw new ProblemException(ProblemType.FORBIDDEN,
						"Solo quien hizo el ajuste lo anula; el administrador, cualquiera.");
			}
			ledger.lock(entry.accountId());
			List<CoinEntry> sameId = coins.findByTypeAndReferenceId(CoinEntryType.REVERSAL, voidId);
			if (!sameId.isEmpty()) {
				CoinEntry previous = sameId.getFirst();
				if (sameId.size() == 1 && entryId.equals(previous.reversalOf())) {
					return new VoidResult(CoinMovement.of(previous, false), true);
				}
				throw new ProblemException(ProblemType.CONFLICT, "Ese id de anulación ya se usó para otro asiento.");
			}
			// Como el viejo, que miraba el archivo después de la idempotencia (CoinGrantVoider.java:85-87): no
			// depende de que el oyente de CohortArchived haya cerrado la cuenta.
			if (guarded.cohort().status() == CohortStatus.ARCHIVED) {
				throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: sus cuentas no cambian.");
			}
			if (coins.existsByReversalOf(entryId)) {
				throw new ProblemException(ProblemType.CONFLICT, "Ese ajuste ya está anulado.");
			}
			Ledger.CoinPosted posted = ledger.postCoins(LedgerSource.GRANTS, entry.accountId(), CoinEntryType.REVERSAL,
					entry.amount().negate(), voidId, entryId, user.accountId(),
					reason == null ? DEFAULT_VOID_REASON : reason, false);
			return new VoidResult(CoinMovement.of(posted.entry(), false), false);
		});
	}

	/** Todo lo que se revisa sin base, antes de abrir la transacción: 400 si algo falta o se pasa. */
	private static Checked check(UUID cohortId, GrantInput input) {
		if (input == null || input.grantId() == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el id del ajuste.");
		}
		String description = GrantConcepts.description(input.concept(), input.operation(), input.reason());
		BigDecimal amount = GrantLimits.amount(input.amount());
		List<UUID> students = GrantLimits.students(input.studentIds());
		String reason = input.concept().requiresReason() ? description : null;
		return new Checked(cohortId, input.grantId(), input.operation(), amount, input.concept(), reason, description,
				students, hash(cohortId, input.operation(), amount, input.concept(), reason, students));
	}

	/** SHA-256 de los datos del pedido, con los alumnos en orden: el mismo pedido da el mismo. */
	private static String hash(UUID cohortId, GrantOperation operation, BigDecimal amount, GrantConcept concept,
			String reason, List<UUID> students) {
		String canonical = String.join("\n", cohortId.toString(), operation.name(), amount.toPlainString(), concept.name(),
				reason == null ? "" : reason, students.stream().map(UUID::toString).sorted().collect(Collectors.joining(",")));
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(canonical.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private record Checked(UUID cohortId, UUID grantId, GrantOperation operation, BigDecimal amount,
			GrantConcept concept, String reason, String description, List<UUID> students, String hash) {
	}
}
