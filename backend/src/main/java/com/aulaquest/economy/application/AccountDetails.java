package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.economy.domain.Account;

/**
 * Una cuenta como la ve quien la pide. Nombre y legajo solo en las vistas del personal, y solo si el
 * alumno todavía cursa (salen del padrón de {@code courses}).
 *
 * @param status {@code OPEN}, {@code UNENROLLED} o {@code ARCHIVED}
 * @param maxLives el máximo de {@code PAR-12} de la organización, ahora
 */
public record AccountDetails(UUID cohortId, UUID studentId, String firstNames, String lastNames, String studentNumber,
		BigDecimal balance, int lives, int reservedLives, int maxLives, String status, Instant closedAt) {

	static AccountDetails of(Account account, RosterStudent student, int maxLives) {
		return new AccountDetails(account.cohortId(), account.studentId(),
				student == null ? null : student.firstNames(), student == null ? null : student.lastNames(),
				student == null ? null : student.studentNumber(), account.balance(), account.lives(),
				account.reservedLives(), maxLives, account.status().name(), account.closedAt());
	}
}
