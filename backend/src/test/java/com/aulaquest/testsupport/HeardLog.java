package com.aulaquest.testsupport;

import java.util.List;
import java.util.stream.Collectors;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

/**
 * Lo que llega al log mientras está abierto, con las trazas. Escucha los loggers y no la consola: los tests unitarios
 * corren en paralelo y la consola es de todos, así que quien la captura a veces no ve su propia línea
 * ({@code test-intermitente}, {@code docs/fallos.md}). También oye lo de los otros tests: sirve para afirmar que un
 * texto propio no salió, o que salió uno que nadie más escribe.
 */
public final class HeardLog implements AutoCloseable {

	private final Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
	private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

	public HeardLog() {
		appender.start();
		root.addAppender(appender);
	}

	/** Deja de escuchar y devuelve todo. */
	public String text() {
		close();
		return List.copyOf(appender.list).stream()
				.map(line -> line.getLoggerName() + " " + line.getFormattedMessage() + (line.getThrowableProxy() == null
						? "" : "\n" + ThrowableProxyUtil.asString(line.getThrowableProxy())))
				.collect(Collectors.joining("\n"));
	}

	@Override
	public void close() {
		root.detachAppender(appender);
	}
}
