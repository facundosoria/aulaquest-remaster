package com.aulaquest.platform.infrastructure.files;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.files.FileProblem;
import com.aulaquest.platform.spi.files.FileTransfers;

/**
 * Hasta 10 bajadas y 4 subidas a la vez en toda la instalación, 2 bajadas por persona, y 10 minutos cada una. El tiempo
 * se mira entre bloque y bloque: un bloqueo más largo lo corta el tiempo de espera de la conexión de Tomcat.
 */
class LimitedFileTransfers implements FileTransfers {

	static final int MAX_DOWNLOADS = 10;
	static final int MAX_UPLOADS = 4;
	static final int MAX_DOWNLOADS_PER_PERSON = 2;
	static final Duration MAX_DURATION = Duration.ofMinutes(10);
	private static final int RETRY_AFTER_SECONDS = 30;

	private final Clock clock;
	private final Map<UUID, Integer> byPerson = new HashMap<>();
	private int downloads;
	private int uploads;

	LimitedFileTransfers(Clock clock) {
		this.clock = clock;
	}

	@Override
	public synchronized Transfer download(UUID accountId) {
		if (downloads >= MAX_DOWNLOADS || byPerson.getOrDefault(accountId, 0) >= MAX_DOWNLOADS_PER_PERSON) {
			throw busy();
		}
		downloads++;
		byPerson.merge(accountId, 1, Integer::sum);
		return new Slot(() -> {
			downloads--;
			byPerson.compute(accountId, (id, count) -> count == 1 ? null : count - 1);
		});
	}

	@Override
	public synchronized Transfer upload() {
		if (uploads >= MAX_UPLOADS) {
			throw busy();
		}
		uploads++;
		return new Slot(() -> uploads--);
	}

	private static ProblemException busy() {
		return new ProblemException(FileProblem.FILES_BUSY, "Hay demasiadas transferencias a la vez. Probá en un momento.",
				Map.of("retryAfterSeconds", RETRY_AFTER_SECONDS));
	}

	private final class Slot implements Transfer {

		private final Instant deadline = clock.instant().plus(MAX_DURATION);
		private final AtomicBoolean open = new AtomicBoolean(true);
		private final Runnable release;

		Slot(Runnable release) {
			this.release = release;
		}

		@Override
		public InputStream limit(InputStream content) {
			return new FilterInputStream(content) {
				@Override
				public int read() throws IOException {
					checkTime();
					return super.read();
				}

				@Override
				public int read(byte[] block, int offset, int length) throws IOException {
					checkTime();
					return super.read(block, offset, length);
				}
			};
		}

		private void checkTime() throws IOException {
			if (clock.instant().isAfter(deadline)) {
				throw new IOException("La transferencia pasó el tiempo máximo.");
			}
		}

		@Override
		public void close() {
			if (open.compareAndSet(true, false)) {
				synchronized (LimitedFileTransfers.this) {
					release.run();
				}
			}
		}
	}
}
