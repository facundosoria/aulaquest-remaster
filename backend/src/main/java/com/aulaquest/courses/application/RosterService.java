package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.RosterStatus;
import com.aulaquest.courses.domain.port.RosterEntries;
import com.aulaquest.courses.domain.rules.RosterCsv;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.identity.spi.StudentInvitations;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** La lista (padrón) de una cohorte: importarla y verla. */
@Service
public class RosterService {

	/** El campo y el código de una fila que ya estaba: se informa y la de la lista no cambia. */
	static final String ALREADY_IN_ROSTER = "ALREADY_IN_ROSTER";
	private static final Sort BY_NAME = Sort.by("lastNames", "firstNames", "email");

	private final RosterEntries entries;
	private final CohortGuard guard;
	private final StudentInvitations students;
	private final CoursesTime time;
	private final TransactionTemplate write;

	public RosterService(RosterEntries entries, CohortGuard guard, StudentInvitations students, CoursesTime time,
			PlatformTransactionManager transactions) {
		this.entries = entries;
		this.guard = guard;
		this.students = students;
		this.time = time;
		this.write = new TransactionTemplate(transactions);
	}

	/**
	 * Suma a la lista las filas buenas del archivo, o ninguna si con ellas pasaría de
	 * {@link RosterEntry#MAX_PER_COHORT}. El archivo no se guarda.
	 *
	 * <p>Se lee y se comprueba antes de tomar la cohorte, que queda tomada solo para contar y guardar: dos cargas a la
	 * vez van de a una.
	 *
	 * @param dryRun informa lo mismo y no guarda
	 */
	public RosterImport importFile(AuthenticatedUser user, UUID cohortId, byte[] file, boolean dryRun) {
		// Antes de leer nada: a quien no puede cargar la lista no se le dice qué está mal en su archivo.
		write.executeWithoutResult(tx -> requireOpen(guard.require(cohortId, user, CohortAccess::canWriteRoster)));
		StudentInvitations.Check accounts = students.check();
		RosterCsv.Result read = RosterCsv.read(file, row -> accounts
				.problemsWith(row.email(), row.firstNames(), row.lastNames())
				.stream()
				.map(problem -> new RosterCsv.Problem(problem.field(), problem.code()))
				.toList());
		return write.execute(tx -> {
			requireOpen(guard.requireLocked(cohortId, user, CohortAccess::canWriteRoster));
			return add(user, cohortId, read, dryRun);
		});
	}

	@Transactional(readOnly = true)
	public Page<RosterEntryView> list(AuthenticatedUser user, UUID cohortId, RosterStatus status, int page, int size) {
		guard.require(cohortId, user, CohortAccess::canReadEnrollments);
		Pageable pageable = Pages.request(page, size, BY_NAME);
		Page<RosterEntry> found = status == null ? entries.findByCohortId(cohortId, pageable)
				: entries.findByCohortIdAndStatus(cohortId, status, pageable);
		return found.map(RosterEntryView::of);
	}

	/** Con la cohorte tomada. */
	private RosterImport add(AuthenticatedUser user, UUID cohortId, RosterCsv.Result read, boolean dryRun) {
		List<RosterEntry> current = entries.findByCohortId(cohortId);
		Set<String> emails = current.stream().map(RosterEntry::email).collect(Collectors.toSet());
		Set<String> numbers = current.stream().map(RosterEntry::studentNumber).filter(Objects::nonNull)
				.collect(Collectors.toSet());
		List<RosterCsv.RowError> errors = new ArrayList<>(read.errors());
		List<RosterCsv.Row> fresh = new ArrayList<>();
		for (RosterCsv.Row row : read.accepted()) {
			if (emails.contains(row.email())) {
				errors.add(new RosterCsv.RowError(row.number(), RosterCsv.EMAIL, ALREADY_IN_ROSTER));
			} else if (row.studentNumber() != null && numbers.contains(row.studentNumber())) {
				errors.add(new RosterCsv.RowError(row.number(), RosterCsv.STUDENT_NUMBER, ALREADY_IN_ROSTER));
			} else {
				fresh.add(row);
			}
		}
		if (current.size() + fresh.size() > RosterEntry.MAX_PER_COHORT) {
			throw new ProblemException(ProblemType.CONFLICT, "La lista llega hasta " + RosterEntry.MAX_PER_COHORT
					+ " personas y ya tiene " + current.size() + ": no entró ninguna fila.");
		}
		if (!dryRun) {
			Instant now = time.now();
			fresh.forEach(row -> entries.save(new RosterEntry(cohortId, row, user.accountId(), now)));
		}
		errors.sort(Comparator.comparingInt(RosterCsv.RowError::row));
		int alreadyThere = read.accepted().size() - fresh.size();
		return new RosterImport(read.rows(), fresh.size(), read.duplicated() + alreadyThere, read.rejected(),
				List.copyOf(errors));
	}

	private static void requireOpen(CohortGuard.Guarded guarded) {
		Cohort cohort = guarded.cohort();
		if (cohort.status() == CohortStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: su lista no cambia.");
		}
	}
}
