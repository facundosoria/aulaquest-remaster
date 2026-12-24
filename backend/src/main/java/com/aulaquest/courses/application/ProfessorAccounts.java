package com.aulaquest.courses.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.StaffAssignment;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountLocks;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.stereotype.Component;

/**
 * Quién puede dar una cohorte, y si hoy cuenta el papel de quien quedó asignado: el único lugar que lo decide. Para
 * asignar, una cuenta activa de la organización que no sea alumno ({@code PLAN.md} §11 n.º 44). Para leer, solo se mira
 * el rol (n.º 585): la asignación de quien hoy es alumno queda guardada y no cuenta; vuelve a contar si vuelve a ser
 * docente. Una de otra organización no existe para {@link AccountDirectory}.
 */
@Component
class ProfessorAccounts {

	/** Los roles con los que se da una cohorte: la lista de lo permitido. */
	private static final Set<String> TEACHING_ROLES = Set.of("ADMIN", "GESTOR", "PROFESSOR");

	private final AccountDirectory accounts;

	private final AccountLocks locks;

	ProfessorAccounts(AccountDirectory accounts, AccountLocks locks) {
		this.accounts = accounts;
		this.locks = locks;
	}

	/**
	 * Toma las cuentas antes de mirarlas: si a la vez les cambian el rol, uno espera al otro.
	 *
	 * @throws ProblemException 400 si alguna no puede dar cohortes
	 */
	void requireTeachers(Collection<UUID> accountIds) {
		Map<UUID, AccountSummary> found = locks.lockAll(accountIds).stream()
				.collect(Collectors.toMap(AccountSummary::id, Function.identity()));
		for (UUID id : accountIds) {
			AccountSummary account = found.get(id);
			if (account == null || !account.isActive() || !teaching(account)) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR,
						"La cuenta " + id + " no puede dar cohortes: tiene que ser una cuenta activa de la "
								+ "organización y no de alumno.", Map.of("accountId", id));
			}
		}
	}

	/** El papel de la cuenta en la cohorte que hoy cuenta. A {@code identity} se le pregunta solo si hay asignación. */
	Optional<StaffRole> roleIn(Cohort cohort, UUID accountId) {
		return cohort.roleOf(accountId).filter(role -> teachesToday(accountId));
	}

	/** Si su rol de hoy le deja tener un papel. El estado (suspendida o de baja) no se mira. */
	boolean teachesToday(UUID accountId) {
		return accounts.find(accountId).filter(ProfessorAccounts::teaching).isPresent();
	}

	/** Las de esas cuentas cuyo papel hoy cuenta, con una sola pregunta. */
	Map<UUID, AccountSummary> teachingById(Collection<UUID> accountIds) {
		return accounts.findAll(Set.copyOf(accountIds)).stream().filter(ProfessorAccounts::teaching)
				.collect(Collectors.toMap(AccountSummary::id, Function.identity()));
	}

	/**
	 * Las asignaciones de una cohorte que hoy cuentan. Sin archivar cuentan todas sin preguntar: {@code identity} no
	 * deja cambiar el rol de quien da una (n.º 569).
	 */
	List<StaffAssignment> counting(List<StaffAssignment> assigned) {
		if (assigned.stream().noneMatch(assignment -> assignment.cohortStatus() == CohortStatus.ARCHIVED)) {
			return assigned;
		}
		Set<UUID> teaching = teachingById(assigned.stream().map(StaffAssignment::accountId).toList()).keySet();
		return assigned.stream().filter(assignment -> teaching.contains(assignment.accountId())).toList();
	}

	private static boolean teaching(AccountSummary account) {
		return TEACHING_ROLES.contains(account.role());
	}

	Map<UUID, AccountSummary> byId(Collection<UUID> accountIds) {
		List<AccountSummary> found = accounts.findAll(Set.copyOf(accountIds));
		return found.stream().collect(Collectors.toMap(AccountSummary::id, Function.identity()));
	}
}
