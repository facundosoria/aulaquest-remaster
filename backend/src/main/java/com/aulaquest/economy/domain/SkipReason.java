package com.aulaquest.economy.domain;

/** Por qué un ajuste manual no se aplicó a un alumno, como el viejo ({@code acc/services/impl/coins/CoinGrantWriter.java:163-183}). */
public enum SkipReason {
	/** Quien hace el ajuste se incluyó a sí mismo. */
	SELF_GRANT,
	ACCOUNT_NOT_FOUND,
	ACCOUNT_CLOSED,
	/** Se le quita más de lo que tiene. */
	INSUFFICIENT_FUNDS
}
