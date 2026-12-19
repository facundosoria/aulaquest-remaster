package com.aulaquest.courses.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FinalStatusBatchTest {

	private static final UUID A = UUID.randomUUID();
	private static final UUID B = UUID.randomUUID();

	@Test
	void conserva_el_orden_del_lote() {
		FinalStatusBatch batch = FinalStatusBatch.of(List.of(entry(B, FinalStatus.REGULAR), entry(A, FinalStatus.PROMOTED)));

		assertThat(batch.statuses()).containsExactly(Map.entry(B, FinalStatus.REGULAR),
				Map.entry(A, FinalStatus.PROMOTED));
	}

	@Test
	void llega_hasta_el_tope() {
		assertThat(FinalStatusBatch.of(entries(FinalStatusBatch.MAX_ITEMS)).statuses()).hasSize(FinalStatusBatch.MAX_ITEMS);
	}

	@Test
	void rechaza_un_lote_vacio_largo_incompleto_o_repetido() {
		List<List<FinalStatusBatch.Entry>> broken = List.of(
				List.of(),
				entries(FinalStatusBatch.MAX_ITEMS + 1),
				List.of(entry(null, FinalStatus.REGULAR)),
				List.of(entry(A, null)),
				Arrays.asList(entry(A, FinalStatus.REGULAR), null),
				List.of(entry(A, FinalStatus.REGULAR), entry(B, FinalStatus.REGULAR), entry(A, FinalStatus.REGULAR)),
				List.of(entry(A, FinalStatus.REGULAR), entry(A, FinalStatus.PROMOTED)));

		for (List<FinalStatusBatch.Entry> entries : broken) {
			assertThatThrownBy(() -> FinalStatusBatch.of(entries)).as("%s", entries)
					.isInstanceOfSatisfying(ProblemException.class,
							problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
		}
		assertThatThrownBy(() -> FinalStatusBatch.of(null)).isInstanceOf(ProblemException.class);
	}

	@Test
	void no_se_puede_cambiar_despues() {
		FinalStatusBatch batch = FinalStatusBatch.of(new ArrayList<>(List.of(entry(A, FinalStatus.REGULAR))));

		assertThatThrownBy(() -> batch.statuses().put(B, FinalStatus.REGULAR))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	private static List<FinalStatusBatch.Entry> entries(int size) {
		return IntStream.range(0, size).mapToObj(i -> entry(UUID.randomUUID(), FinalStatus.REGULAR)).toList();
	}

	private static FinalStatusBatch.Entry entry(UUID enrollmentId, FinalStatus status) {
		return new FinalStatusBatch.Entry(enrollmentId, status);
	}
}
