package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.aulaquest.economy.domain.rules.GrantConcept;
import com.aulaquest.economy.domain.rules.GrantOperation;

/** Un ajuste manual como llega, sin revisar. */
public record GrantInput(UUID grantId, GrantOperation operation, BigDecimal amount, GrantConcept concept, String reason,
		List<UUID> studentIds) {
}
