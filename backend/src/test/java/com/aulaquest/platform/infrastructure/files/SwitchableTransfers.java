package com.aulaquest.platform.infrastructure.files;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import com.aulaquest.platform.spi.files.FileTransfers;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * El {@link FileTransfers} de los tests de integración: el de la aplicación, salvo mientras un test lo vence para ver
 * qué pasa con una transferencia que pasó el tiempo máximo. El contexto sigue siendo uno.
 */
public class SwitchableTransfers implements FileTransfers {

	private final FileTransfers configured;
	private volatile FileTransfers current;

	SwitchableTransfers(FileTransfers configured) {
		this.configured = configured;
		this.current = configured;
	}

	/** Toda transferencia que se tome de acá en más ya pasó su tiempo; cerrar lo deshace. */
	public AutoCloseable expired() {
		current = new LimitedFileTransfers(new Leaping());
		return () -> current = configured;
	}

	@Override
	public Transfer download(UUID accountId) {
		return current.download(accountId);
	}

	@Override
	public Transfer upload() {
		return current.upload();
	}

	/** Cada vez que se le pregunta la hora, pasó una más que el tiempo máximo. */
	private static final class Leaping extends Clock {

		private Instant now = Instant.EPOCH;

		@Override
		public synchronized Instant instant() {
			now = now.plus(LimitedFileTransfers.MAX_DURATION).plus(Duration.ofMinutes(1));
			return now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class Config {

		@Bean
		@Primary
		SwitchableTransfers switchableTransfers(FilesConfig files, Clock clock) {
			return new SwitchableTransfers(files.fileTransfers(clock));
		}
	}
}
