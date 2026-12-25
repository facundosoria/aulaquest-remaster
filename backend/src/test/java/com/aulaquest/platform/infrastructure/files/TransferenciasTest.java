package com.aulaquest.platform.infrastructure.files;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.files.FileProblem;
import com.aulaquest.platform.spi.files.FileTransfers.Transfer;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransferenciasTest {

	private Instant now = Instant.parse("2026-03-01T12:00:00Z");
	private final Clock clock = new Clock() {
		@Override
		public Instant instant() {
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
	};
	private final LimitedFileTransfers transfers = new LimitedFileTransfers(clock);

	@Test
	void la_bajada_once_y_la_tercera_de_una_persona_no_entran_hasta_que_se_suelta_una() {
		UUID ana = UUID.randomUUID();
		List<Transfer> open = new ArrayList<>(List.of(transfers.download(ana), transfers.download(ana)));
		busy(() -> transfers.download(ana));
		for (int person = 0; person < 4; person++) {
			UUID other = UUID.randomUUID();
			open.add(transfers.download(other));
			open.add(transfers.download(other));
		}
		busy(() -> transfers.download(UUID.randomUUID()));

		open.getFirst().close();
		// Cerrar dos veces no libera dos lugares.
		open.getFirst().close();
		transfers.download(ana);
		busy(() -> transfers.download(UUID.randomUUID()));
	}

	@Test
	void las_subidas_son_cuatro_y_no_ocupan_lugar_de_bajadas() {
		List<Transfer> open = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			open.add(transfers.upload());
		}
		busy(transfers::upload);
		transfers.download(UUID.randomUUID());
		open.getFirst().close();
		transfers.upload();
		busy(transfers::upload);
	}

	@Test
	void a_los_10_minutos_se_corta_y_libera_su_lugar() throws IOException {
		UUID ana = UUID.randomUUID();
		transfers.download(ana);
		assertThatThrownBy(() -> {
			try (Transfer slow = transfers.download(ana);
					InputStream in = slow.limit(new ByteArrayInputStream(new byte[100]))) {
				now = now.plus(Duration.ofMinutes(10));
				assertThat(in.read(new byte[10])).isEqualTo(10);
				assertThat(in.read()).isZero();
				now = now.plusSeconds(1);
				in.transferTo(java.io.OutputStream.nullOutputStream());
			}
		}).isInstanceOf(IOException.class);

		transfers.download(ana);
		busy(() -> transfers.download(ana));
	}

	private static void busy(ThrowingCallable call) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ProblemException.class, problem -> {
			assertThat(problem.type()).isEqualTo(FileProblem.FILES_BUSY);
			assertThat(problem.properties()).containsKey("retryAfterSeconds");
		});
	}
}
