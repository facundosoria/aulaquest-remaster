package com.aulaquest.economy.application;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.CoinEntry;
import com.aulaquest.economy.domain.EconomyAccess;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.economy.domain.port.CoinEntries;
import com.aulaquest.economy.domain.port.Items;
import com.aulaquest.economy.domain.port.LifeEntries;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Las cuentas, sus movimientos y su inventario, para leer. Lo que cambia una cuenta es del {@code Ledger}. */
@Service
public class EconomyAccountService {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
	private static final Sort NEWEST_ITEM_FIRST = Sort.by(Sort.Order.desc("acquiredAt"), Sort.Order.desc("id"));

	private final Accounts accounts;
	private final CoinEntries coins;
	private final LifeEntries lives;
	private final Items items;
	private final AccountOpener opener;
	private final EconomyGuard guard;
	private final CohortRoster roster;
	private final LivesParameters parameters;

	public EconomyAccountService(Accounts accounts, CoinEntries coins, LifeEntries lives, Items items, AccountOpener opener,
			EconomyGuard guard, CohortRoster roster, LivesParameters parameters) {
		this.accounts = accounts;
		this.coins = coins;
		this.lives = lives;
		this.items = items;
		this.opener = opener;
		this.guard = guard;
		this.roster = roster;
		this.parameters = parameters;
	}

	/**
	 * La cuenta del alumno en la cohorte. Si no existe pero cursa, se abre ahora ({@link AccountOpener});
	 * si no cursa ni tiene cuenta, 404. Una cerrada se sigue viendo. Puede escribir: asegurar abre o
	 * reabre la cuenta, y pregunta a {@code courses} con la cohorte bloqueada para compartir, que
	 * PostgreSQL no permite en una transacción de solo lectura.
	 */
	@Transactional
	public AccountDetails mine(AuthenticatedUser user, UUID cohortId) {
		requireStudent(user);
		opener.ensure(cohortId, user.accountId(), null);
		return AccountDetails.of(own(user, cohortId), null, parameters.current().max());
	}

	/** Las cuentas de la cohorte, la más nueva primero, con nombre y legajo de los que cursan. */
	@Transactional(readOnly = true)
	public Page<AccountDetails> list(AuthenticatedUser user, UUID cohortId, int page, int size) {
		guard.require(cohortId, user, EconomyAccess::canSeeAccounts);
		Pageable pageable = Pages.request(page, size, NEWEST_FIRST);
		Map<UUID, RosterStudent> names = names(cohortId);
		int max = parameters.current().max();
		return accounts.findByCohortId(cohortId, pageable)
				.map(account -> AccountDetails.of(account, names.get(account.studentId()), max));
	}

	@Transactional(readOnly = true)
	public AccountDetails one(AuthenticatedUser user, UUID cohortId, UUID studentId) {
		guard.require(cohortId, user, EconomyAccess::canSeeAccounts);
		Account account = accounts.findByCohortIdAndStudentId(cohortId, studentId).orElseThrow(Ledger::noAccount);
		return AccountDetails.of(account, names(cohortId).get(studentId), parameters.current().max());
	}

	@Transactional(readOnly = true)
	public Page<CoinMovement> coinMovements(AuthenticatedUser user, UUID cohortId, UUID studentId, int page, int size) {
		Account account = readable(user, cohortId, studentId);
		Page<CoinEntry> found = coins.findByAccountId(account.id(), Pages.request(page, size, NEWEST_FIRST));
		Set<UUID> voided = found.isEmpty() ? Set.of() : Set.copyOf(coins.findReversed(found.map(CoinEntry::id).getContent()));
		return found.map(entry -> CoinMovement.of(entry, voided.contains(entry.id())));
	}

	@Transactional(readOnly = true)
	public Page<LifeMovement> lifeMovements(AuthenticatedUser user, UUID cohortId, UUID studentId, int page, int size) {
		Account account = readable(user, cohortId, studentId);
		return lives.findByAccountId(account.id(), Pages.request(page, size, NEWEST_FIRST)).map(LifeMovement::of);
	}

	@Transactional(readOnly = true)
	public Page<ItemLine> items(AuthenticatedUser user, UUID cohortId, UUID studentId, int page, int size) {
		Account account = readable(user, cohortId, studentId);
		return items.findByAccountId(account.id(), Pages.request(page, size, NEWEST_ITEM_FIRST)).map(ItemLine::of);
	}

	/**
	 * La cuenta cuyos movimientos se piden: con {@code studentId} nulo, la propia (alumno); si no, la de
	 * ese alumno (solo el administrador).
	 */
	private Account readable(AuthenticatedUser user, UUID cohortId, UUID studentId) {
		if (studentId == null) {
			requireStudent(user);
			return own(user, cohortId);
		}
		guard.require(cohortId, user, EconomyAccess::canSeeStudentDetail);
		return accounts.findByCohortIdAndStudentId(cohortId, studentId).orElseThrow(Ledger::noAccount);
	}

	/**
	 * De otra organización, o de una cohorte que no cursa, no existe. Retirado, tampoco: como el viejo,
	 * que pedía a {@code courses} que siguiera siendo alumno de la cohorte. La de una cohorte archivada
	 * sí se ve, solo si estaba abierta al archivar: el viejo pedía que la cuenta cerrada lo fuera por el
	 * archivo y que estuviera activa en ese momento
	 * ({@code acc/services/impl/accounts/GatewayCourseAuthorizationAdapter.java:144-152}).
	 */
	private Account own(AuthenticatedUser user, UUID cohortId) {
		return accounts.findByCohortIdAndStudentId(cohortId, user.accountId())
				.filter(account -> account.status() != AccountStatus.UNENROLLED && !account.withdrawnAtArchive())
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No tiene cuenta en esa cohorte."));
	}

	private static void requireStudent(AuthenticatedUser user) {
		if (!EconomyAccess.canSeeOwn(user.permissions())) {
			throw new ProblemException(ProblemType.FORBIDDEN, "Solo un alumno tiene cuenta propia.");
		}
	}

	private Map<UUID, RosterStudent> names(UUID cohortId) {
		return roster.validatedStudents(cohortId).stream()
				.collect(Collectors.toMap(RosterStudent::accountId, Function.identity(), (a, b) -> a));
	}
}
