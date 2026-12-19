package com.aulaquest.economy.api.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.aulaquest.economy.application.GrantResult;

/** A quién se le aplicó (con el asiento y el saldo que quedó) y a quién no, con el motivo. */
public record CoinGrantResponse(UUID grantId, String operation, BigDecimal amount, String concept, List<Applied> applied,
		List<Skipped> skipped) {

	public static CoinGrantResponse of(GrantResult result) {
		return new CoinGrantResponse(result.grantId(), result.operation(), result.amount(), result.concept(),
				result.applied().stream().map(a -> new Applied(a.studentId(), a.entryId(), a.balanceAfter())).toList(),
				result.skipped().stream().map(s -> new Skipped(s.studentId(), s.reason())).toList());
	}

	public record Applied(UUID studentId, UUID entryId, BigDecimal balanceAfter) {
	}

	/** @param reason {@code SELF_GRANT}, {@code ACCOUNT_NOT_FOUND}, {@code ACCOUNT_CLOSED} o {@code INSUFFICIENT_FUNDS} */
	public record Skipped(UUID studentId, String reason) {
	}
}
