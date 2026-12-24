package com.aulaquest.chat.infrastructure;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.aulaquest.chat.domain.port.UnreadableActions;
import com.aulaquest.chat.domain.port.UnreadableMessages;
import com.aulaquest.chat.domain.port.UnreadableTexts;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * Junta los mensajes que una transacción no pudo leer y los anota en una sola línea al terminarla, con la cantidad por
 * motivo; además cuenta cada uno en la métrica {@value #METRIC}, etiquetada por motivo. La métrica queda en el
 * registro de la aplicación: hoy actuator solo publica {@code health}.
 */
@Component
class UnreadableMessagesReport implements UnreadableMessages, UnreadableTexts, UnreadableActions {

	static final String METRIC = "chat.encryption.decrypt.failures";
	/** Tope de ids de mensajes y de ids de clave en la línea: los dos salen de lo que hay en la base. */
	private static final int IDS_IN_LINE = 10;
	private static final Logger LOG = LoggerFactory.getLogger(UnreadableMessagesReport.class);

	private final MeterRegistry meters;

	UnreadableMessagesReport(MeterRegistry meters) {
		this.meters = meters;
	}

	@Override
	public void add(UUID messageId, Reason reason, String keyId) {
		add(messageId.toString(), true, reason, keyId);
	}

	@Override
	public void add(UUID reportId, String column, Reason reason, String keyId) {
		add(reportId + " (" + column + " del reporte)", false, reason, keyId);
	}

	@Override
	public void addAction(UUID actionId, Reason reason, String keyId) {
		add(actionId + " (motivo del registro de moderación)", false, reason, keyId);
	}

	private void add(String id, boolean message, Reason reason, String keyId) {
		meters.counter(METRIC, "reason", reason.name().toLowerCase(Locale.ROOT)).increment();
		Failure failure = new Failure(reason, keyId, message);
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			log(Map.of(id, failure));
			return;
		}
		Read read = TransactionSynchronizationManager.getSynchronizations().stream()
				.filter(Read.class::isInstance).map(Read.class::cast).findFirst().orElseGet(() -> {
					Read first = new Read();
					TransactionSynchronizationManager.registerSynchronization(first);
					return first;
				});
		read.failures.put(id, failure);
	}

	private static void log(Map<String, Failure> failures) {
		List<String> missingKeys = failures.values().stream().map(Failure::keyId).filter(Objects::nonNull).distinct()
				.sorted().toList();
		String keys = missingKeys.stream().limit(IDS_IN_LINE).toList()
				+ (missingKeys.size() > IDS_IN_LINE ? " y " + (missingKeys.size() - IDS_IN_LINE) + " más" : "");
		String what = failures.values().stream().allMatch(Failure::message) ? "mensajes" : "textos";
		LOG.error("Chat: {} {} sin poder leerse: {} con una clave que no está configurada {}, {} que no se "
				+ "autentican (tocados o movidos) y {} sin cifrar. Ids (hasta {}): {}", failures.size(),
				what, count(failures, Reason.MISSING_KEY), keys, count(failures, Reason.NOT_AUTHENTIC),
				count(failures, Reason.PLAINTEXT), IDS_IN_LINE,
				failures.keySet().stream().limit(IDS_IN_LINE).toList());
	}

	private static long count(Map<String, Failure> failures, Reason reason) {
		return failures.values().stream().filter(failure -> failure.reason() == reason).count();
	}

	private record Failure(Reason reason, String keyId, boolean message) {
	}

	/** Lo que junta una transacción. */
	private static final class Read implements TransactionSynchronization {

		private final Map<String, Failure> failures = new LinkedHashMap<>();

		@Override
		public void afterCompletion(int status) {
			log(failures);
		}
	}
}
