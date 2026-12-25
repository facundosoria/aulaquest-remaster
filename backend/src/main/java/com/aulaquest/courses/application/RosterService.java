package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.RosterStatus;
import com.aulaquest.courses.domain.port.RosterEntries;
import com.aulaquest.courses.domain.rules.RosterCsv;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.identity.spi.AccountDirectory;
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

/** La lista (padrón) de una cohorte: importarla, verla, agregar o borrar de a uno y encolar las invitaciones. */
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
	private final RosterEnrollments enrollments;
	private final AccountDirectory accounts;

	public RosterService(RosterEntries entries, CohortGuard guard, StudentInvitations students, CoursesTime time,
			PlatformTransactionManager transactions, RosterEnrollments enrollments, AccountDirectory accounts) {
		this.enrollments = enrollments;
		this.accounts = accounts;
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
		RosterCsv.Result read = RosterCsv.read(file, accountCheck());
		return write.execute(tx -> {
			requireOpen(guard.requireLocked(cohortId, user, CohortAccess::canWriteRoster));
			return add(user, cohortId, read, dryRun);
		});
	}

	/**
	 * Agrega una persona, con las mismas reglas y el mismo tope que una fila del archivo.
	 *
	 * @throws ProblemException 400 si un dato no sirve y 409 si ya está, los dos con
	 *     {@code errors: [{field, code}]}; 409 sin esa lista si la lista está llena
	 */
	public RosterEntryView add(AuthenticatedUser user, UUID cohortId, String email, String firstNames,
			String lastNames, String studentNumber) {
		write.executeWithoutResult(tx -> requireOpen(guard.require(cohortId, user, CohortAccess::canWriteRoster)));
		RosterCsv.Result read = RosterCsv.one(email, firstNames, lastNames, studentNumber, accountCheck());
		if (!read.errors().isEmpty()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Hay datos que no sirven.",
					Map.of("errors", read.errors().stream().map(error -> fieldError(error.field(), error.code()))
							.toList()));
		}
		RosterCsv.Row row = read.accepted().getFirst();
		return write.execute(tx -> {
			requireOpen(guard.requireLocked(cohortId, user, CohortAccess::canWriteRoster));
			List<RosterEntry> current = entries.findByCohortId(cohortId);
			if (current.stream().anyMatch(entry -> entry.email().equals(row.email()))) {
				throw alreadyThere(RosterCsv.EMAIL);
			}
			if (row.studentNumber() != null
					&& current.stream().anyMatch(entry -> row.studentNumber().equals(entry.studentNumber()))) {
				throw alreadyThere(RosterCsv.STUDENT_NUMBER);
			}
			requireRoom(current.size(), 1);
			return RosterEntryView.of(entries.save(new RosterEntry(cohortId, row, user.accountId(), time.now())));
		});
	}

	/** Con la cohorte tomada, que es lo que toma quien usa una fila: no se borra una que se está usando. */
	public void delete(AuthenticatedUser user, UUID cohortId, UUID entryId) {
		write.executeWithoutResult(tx -> {
			requireOpen(guard.requireLocked(cohortId, user, CohortAccess::canWriteRoster));
			RosterEntry entry = entries.findForUpdateByIdAndCohortId(entryId, cohortId).orElseThrow(
					() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa fila de la lista."));
			if (entry.isUsed()) {
				throw new ProblemException(ProblemType.CONFLICT,
						"Esa fila ya se usó para una inscripción: no se borra.");
			}
			entries.delete(entry);
		});
	}

	@Transactional(readOnly = true)
	public Page<RosterEntryView> list(AuthenticatedUser user, UUID cohortId, RosterStatus status, int page, int size) {
		guard.require(cohortId, user, CohortAccess::canReadEnrollments);
		if (status == RosterStatus.ACTIVATED) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "ACTIVATED no se filtra: se ve entre las INVITED.");
		}
		Pageable pageable = Pages.request(page, size, BY_NAME);
		Page<RosterEntry> found = status == null ? entries.findByCohortId(cohortId, pageable)
				: entries.findByCohortIdAndStatus(cohortId, status, pageable);
		// Solo por las invitadas: "no se puede invitar" junto a "activó" delataría una cuenta suspendida.
		Set<String> activated = accounts.activatedStudents(found.stream()
				.filter(entry -> entry.status() == RosterStatus.INVITED).map(RosterEntry::email).toList());
		return found.map(entry -> RosterEntryView.of(entry,
				entry.status() == RosterStatus.INVITED && activated.contains(entry.email()) ? RosterStatus.ACTIVATED
						: entry.status()));
	}

	/**
	 * Encola para invitar: sin {@code entryIds}, las que nunca se invitaron; con ellos, esas, también para volver a
	 * invitar. Quien ya tiene una inscripción en la cohorte se saltea.
	 *
	 * @return cuántas quedaron encoladas por este pedido
	 */
	public int invite(AuthenticatedUser user, UUID cohortId, List<UUID> entryIds) {
		if (entryIds != null && (entryIds.size() > RosterEntry.MAX_PER_COHORT
				|| entryIds.stream().anyMatch(Objects::isNull))) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"Se nombran hasta " + RosterEntry.MAX_PER_COHORT + " filas, sin vacías.");
		}
		return write.execute(tx -> {
			Cohort cohort = guard.requireLocked(cohortId, user, CohortAccess::canWriteRoster).cohort();
			if (cohort.status() != CohortStatus.ACTIVE) {
				throw new ProblemException(ProblemType.CONFLICT, "Solo se invita con la cohorte activa.");
			}
			List<RosterEntry> list = entries.findForUpdateByCohortIdOrderById(cohortId);
			Set<UUID> named = entryIds == null ? null : new HashSet<>(entryIds);
			if (named != null && !list.stream().map(RosterEntry::id).collect(Collectors.toSet()).containsAll(named)) {
				throw new ProblemException(ProblemType.NOT_FOUND, "No existe esa fila de la lista.");
			}
			Set<String> enrolled = enrollments.emails(cohortId);
			Instant now = time.now();
			return (int) list.stream()
					.filter(entry -> named == null ? entry.status() == RosterStatus.NOT_INVITED
							: named.contains(entry.id()))
					.filter(entry -> !enrolled.contains(entry.email()))
					.filter(entry -> entry.queue(now))
					.count();
		});
	}

	/** Lo que {@code identity} no aceptaría de cada fila; consulta lo de la organización una sola vez. */
	private Function<RosterCsv.Row, List<RosterCsv.Problem>> accountCheck() {
		StudentInvitations.Check accounts = students.check();
		return row -> accounts.problemsWith(row.email(), row.firstNames(), row.lastNames())
				.stream()
				.map(problem -> new RosterCsv.Problem(problem.field(), problem.code()))
				.toList();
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
		requireRoom(current.size(), fresh.size());
		if (!dryRun) {
			Instant now = time.now();
			fresh.forEach(row -> entries.save(new RosterEntry(cohortId, row, user.accountId(), now)));
		}
		errors.sort(Comparator.comparingInt(RosterCsv.RowError::row));
		int alreadyThere = read.accepted().size() - fresh.size();
		return new RosterImport(read.rows(), fresh.size(), read.duplicated() + alreadyThere, read.rejected(),
				List.copyOf(errors));
	}

	private static void requireRoom(int current, int more) {
		if (current + more > RosterEntry.MAX_PER_COHORT) {
			throw new ProblemException(ProblemType.CONFLICT, "La lista llega hasta " + RosterEntry.MAX_PER_COHORT
					+ " personas y ya tiene " + current + ": no entró ninguna fila.");
		}
	}

	private static ProblemException alreadyThere(String field) {
		return new ProblemException(ProblemType.CONFLICT, "Ya está en la lista.",
				Map.of("errors", List.of(fieldError(field, ALREADY_IN_ROSTER))));
	}

	private static Map<String, String> fieldError(String field, String code) {
		return Map.of("field", field, "code", code);
	}

	private static void requireOpen(CohortGuard.Guarded guarded) {
		Cohort cohort = guarded.cohort();
		if (cohort.status() == CohortStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: su lista no cambia.");
		}
	}
}
