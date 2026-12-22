package com.aulaquest.platform.spi.error;

import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.Set;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.TransactionTimedOutException;

/**
 * El único lugar que dice qué es una falla de infraestructura de la base (503, "intentá de nuevo"): no hay
 * conexión, se cortó, se agotó el pool o venció el tiempo. Es una lista de lo que sí; todo lo demás, incluido un
 * error de SQL o de programación, es un 500.
 */
public final class DatabaseOutage {

	/**
	 * Clases de SQLSTATE (sus dos primeros caracteres): 08 conexión, 53 sin recursos (conexiones, disco, memoria),
	 * 57 intervención del operador (apagado, conexión terminada, consulta cancelada por tiempo), 58 error del sistema.
	 */
	private static final Set<String> CLASSES = Set.of("08", "53", "57", "58");

	/** Conexión cerrada por una transacción que quedó ociosa o que pasó su tiempo máximo. */
	private static final Set<String> STATES = Set.of("25P03", "25P04");

	private static final int MAX_DEPTH = 20;

	private DatabaseOutage() {
	}

	public static boolean causedBy(Throwable failure) {
		Throwable cause = failure;
		for (int depth = 0; cause != null && depth < MAX_DEPTH; depth++, cause = cause.getCause()) {
			if (cause instanceof CannotCreateTransactionException || cause instanceof DataAccessResourceFailureException
					|| cause instanceof QueryTimeoutException || cause instanceof TransactionTimedOutException
					|| cause instanceof SQLTransientConnectionException
					|| cause instanceof SQLNonTransientConnectionException || cause instanceof SQLRecoverableException
					|| cause instanceof SQLTimeoutException) {
				return true;
			}
			if (cause instanceof SQLException sql && isOutageState(sql.getSQLState())) {
				return true;
			}
			// Si falla el rollback, la excepción que lo provocó viaja aparte y no como causa.
			if (cause instanceof TransactionSystemException transaction && transaction.getApplicationException() != null
					&& causedBy(transaction.getApplicationException())) {
				return true;
			}
		}
		return false;
	}

	private static boolean isOutageState(String state) {
		return state != null && state.length() == 5 && (CLASSES.contains(state.substring(0, 2)) || STATES.contains(state));
	}
}
