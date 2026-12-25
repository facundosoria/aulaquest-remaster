package com.aulaquest.platform.infrastructure.logging;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import org.hibernate.JDBCException;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;

/**
 * El único punto por el que pasa lo que un error de la base lleva al log ({@code PLAN.md} §11 n.º 873 y 874). El mensaje
 * principal de PostgreSQL puede citar el valor de una fila, y lo copian Hibernate, las excepciones que lo envuelven y
 * cualquiera que registre una traza. Solo queda escrito el mensaje que está en la lista de {@link #SAFE}; de los demás
 * quedan la clase, el SQLSTATE y la traza.
 *
 * <p>Es un {@link TurboFilter}: ve cada línea antes de que exista, de cualquier logger y hacia cualquier salida. La que
 * hay que cambiar la descarta y la vuelve a escribir limpia.
 */
public final class DatabaseLogRedaction extends TurboFilter {

	static final String OMITTED = "(mensaje de la base omitido)";

	private static final String NAME = "aulaquest-database-log-redaction";

	private static final String ID = "\"[A-Za-z0-9_]+\"";

	/** Los mensajes que nombran tablas, columnas y restricciones, o que son un texto fijo: nunca un valor. */
	private static final Pattern SAFE = Pattern.compile("(Batch entry \\d+ <unknown> was aborted: )?"
			+ "(ERROR: (duplicate key value violates unique constraint " + ID
			+ "|insert or update on table " + ID + " violates foreign key constraint " + ID
			+ "|update or delete on table " + ID + " violates foreign key constraint " + ID + " on table " + ID
			+ "|new row for relation " + ID + " violates check constraint " + ID
			+ "|null value in column " + ID + " of relation " + ID + " violates not-null constraint"
			+ "|deadlock detected"
			+ "|could not serialize access due to concurrent (update|delete)"
			+ "|canceling statement due to (lock|statement) timeout)"
			+ "|An I/O error occurred while sending to the backend\\."
			+ "|This connection has been closed\\."
			+ "|Connection to [A-Za-z0-9.:\\[\\]_-]+ refused\\. Check that the hostname and port are correct and that the "
			+ "postmaster is accepting TCP/IP connections\\.)"
			+ "( +Call getNextException to see other errors in the batch\\.)?");

	/** El logger de Hibernate que escribe el mensaje de la base como texto de la línea, no como excepción. */
	private static final String COPIES_MESSAGES = "org.hibernate.orm.jdbc.error";

	/** De ese, la línea que no trae texto de la base: la del SQLSTATE. */
	private static final String OWN_LINE = "HHH000247: ErrorCode";

	/** Lo pone en el contexto de logging, una sola vez. */
	public static void install() {
		LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
		if (context.getTurboFilterList().stream().noneMatch(filter -> NAME.equals(filter.getName()))) {
			DatabaseLogRedaction filter = new DatabaseLogRedaction();
			filter.setName(NAME);
			filter.setContext(context);
			filter.start();
			context.addTurboFilter(filter);
		}
	}

	@Override
	public FilterReply decide(Marker marker, Logger logger, Level level, String format, Object[] params,
			Throwable thrown) {
		if (format == null || !level.isGreaterOrEqual(logger.getEffectiveLevel())) {
			return FilterReply.NEUTRAL;
		}
		Object[] arguments = params == null ? new Object[0] : params.clone();
		Throwable failure = thrown;
		// En la forma de SLF4J la excepción viaja como último argumento.
		if (failure == null && arguments.length > 0 && arguments[arguments.length - 1] instanceof Throwable last) {
			failure = last;
			arguments = Arrays.copyOf(arguments, arguments.length - 1);
		}
		boolean changed = false;
		for (int i = 0; i < arguments.length; i++) {
			if (arguments[i] instanceof Throwable argument && fromDatabase(argument)) {
				arguments[i] = redacted(argument, new IdentityHashMap<>());
				changed = true;
			}
		}
		String message = format;
		if (COPIES_MESSAGES.equals(logger.getName()) && !format.startsWith(OWN_LINE)
				&& !SAFE.matcher(format.strip()).matches() && !OMITTED.equals(format)) {
			message = OMITTED;
			arguments = new Object[0];
			changed = true;
		}
		if (failure != null && fromDatabase(failure)) {
			failure = redacted(failure, new IdentityHashMap<>());
			changed = true;
		}
		if (!changed) {
			return FilterReply.NEUTRAL;
		}
		logger.log(marker, Logger.FQCN, Level.toLocationAwareLoggerInteger(level), message, arguments, failure);
		return FilterReply.DENY;
	}

	private static boolean fromDatabase(Throwable failure) {
		return search(failure, new IdentityHashMap<>());
	}

	private static boolean search(Throwable failure, Map<Throwable, Boolean> seen) {
		if (failure == null || seen.put(failure, true) != null) {
			return false;
		}
		return isSqlException(failure) || search(failure.getCause(), seen)
				|| Arrays.stream(failure.getSuppressed()).anyMatch(suppressed -> search(suppressed, seen));
	}

	/**
	 * Por el nombre de la superclase: el código de la app no toca {@code java.sql}, y el driver queda en
	 * {@code runtime} para que ningún módulo pueda usarlo.
	 */
	private static boolean isSqlException(Throwable failure) {
		for (Class<?> type = failure.getClass(); type != null; type = type.getSuperclass()) {
			if ("java.sql.SQLException".equals(type.getName())) {
				return true;
			}
		}
		return false;
	}

	/** La misma cadena de causas y las mismas trazas, sin los mensajes: el de arriba suele copiar el de abajo. */
	private static Throwable redacted(Throwable failure, Map<Throwable, Boolean> seen) {
		seen.put(failure, true);
		StringBuilder description = new StringBuilder(failure.getClass().getName());
		// El SQLSTATE se lee de la excepción de Hibernate, como en DatabaseOutage.
		if (failure instanceof JDBCException database) {
			description.append(" [SQLSTATE ").append(database.getSQLState()).append(']');
		}
		if (failure instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
			description.append(" [restricción ").append(violation.getConstraintName()).append(']');
		}
		if (isSqlException(failure) && failure.getMessage() != null
				&& SAFE.matcher(failure.getMessage().strip()).matches()) {
			description.append(' ').append(failure.getMessage().strip());
		}
		DatabaseFailure copy = new DatabaseFailure(description.toString());
		copy.setStackTrace(failure.getStackTrace());
		if (failure.getCause() != null && !seen.containsKey(failure.getCause())) {
			copy.initCause(redacted(failure.getCause(), seen));
		}
		for (Throwable suppressed : failure.getSuppressed()) {
			if (!seen.containsKey(suppressed)) {
				copy.addSuppressed(redacted(suppressed, seen));
			}
		}
		return copy;
	}

	/** Lo que se escribe en lugar de la excepción original. */
	static final class DatabaseFailure extends RuntimeException {

		private static final long serialVersionUID = 1L;

		private DatabaseFailure(String description) {
			super(description);
		}

		@Override
		public synchronized Throwable fillInStackTrace() {
			return this;
		}
	}
}
