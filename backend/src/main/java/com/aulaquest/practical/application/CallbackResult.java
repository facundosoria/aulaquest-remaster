package com.aulaquest.practical.application;

/** El {@code result} con el que el callback de GitHub vuelve al front ({@code plan.md}, "API"). */
public enum CallbackResult {
	CONNECTED,
	INVALID_STATE,
	NOT_AUTHORIZED,
	NOT_ORGANIZATION,
	ALREADY_CONNECTED,
	ACCOUNT_MISMATCH,
	FAILED
}
