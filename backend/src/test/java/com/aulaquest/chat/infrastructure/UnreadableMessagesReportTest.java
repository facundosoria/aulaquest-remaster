package com.aulaquest.chat.infrastructure;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.aulaquest.chat.domain.port.UnreadableMessages.Reason;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import static org.assertj.core.api.Assertions.assertThat;

/** El tope de la línea de mensajes ilegibles: los ids de clave salen de la base. */
class UnreadableMessagesReportTest {

	@ParameterizedTest
	@CsvSource({ "10, ''", "11, ' y 1 más'", "25, ' y 15 más'" })
	void la_linea_nombra_hasta_10_claves_y_dice_cuantas_quedan_afuera(int cuantas, String resto) {
		// Un prefijo propio: otros tests escriben en el mismo logger a la vez.
		String prefijo = "tope" + cuantas + "-";
		Logger logger = (Logger) LoggerFactory.getLogger(UnreadableMessagesReport.class);
		ListAppender<ILoggingEvent> lineas = new ListAppender<>();
		lineas.start();
		logger.addAppender(lineas);
		UnreadableMessagesReport aviso = new UnreadableMessagesReport(new SimpleMeterRegistry());
		TransactionSynchronizationManager.initSynchronization();
		try {
			for (int i = 1; i <= cuantas; i++) {
				aviso.add(UUID.randomUUID(), Reason.MISSING_KEY, prefijo + "%02d".formatted(i));
			}
			TransactionSynchronizationManager.getSynchronizations()
					.forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
		}
		finally {
			TransactionSynchronizationManager.clearSynchronization();
			logger.detachAppender(lineas);
		}

		String linea = lineas.list.stream().map(ILoggingEvent::getFormattedMessage)
				.filter(mensaje -> mensaje.contains(prefijo)).findFirst().orElseThrow();
		assertThat(linea).contains(prefijo + "10]" + resto + ",").doesNotContain(prefijo + "11");
	}
}
