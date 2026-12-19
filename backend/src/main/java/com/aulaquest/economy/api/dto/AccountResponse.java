package com.aulaquest.economy.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.application.AccountDetails;

/**
 * Una cuenta. Nombre y legajo solo en las vistas del personal.
 *
 * @param status {@code OPEN}, {@code UNENROLLED} o {@code ARCHIVED}
 */
public record AccountResponse(UUID cohortId, UUID studentId, String firstNames, String lastNames, String studentNumber,
		BigDecimal balance, int lives, int reservedLives, int maxLives, String status, Instant closedAt) {

	public static AccountResponse of(AccountDetails account) {
		return new AccountResponse(account.cohortId(), account.studentId(), account.firstNames(), account.lastNames(),
				account.studentNumber(), account.balance(), account.lives(), account.reservedLives(), account.maxLives(),
				account.status(), account.closedAt());
	}
}
