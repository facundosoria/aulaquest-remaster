package com.aulaquest.chat.application;

import java.time.Instant;
import java.util.UUID;

/** Una cuenta que quien pide bloqueó, con su nombre (nulo si la cuenta ya no existe) y desde cuándo. */
public record BlockDetails(UUID accountId, String firstNames, String lastNames, Instant since) {
}
