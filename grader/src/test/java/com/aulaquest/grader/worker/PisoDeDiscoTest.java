package com.aulaquest.grader.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Decisión 368: el piso de lugar libre y que se mida el disco de verdad. */
class PisoDeDiscoTest {

	@TempDir
	Path dir;

	@Test
	void el_piso_es_de_256_mib() {
		assertThat(WorkFolders.MIN_FREE_BYTES).isEqualTo(268_435_456L);
	}

	@Test
	void el_lugar_libre_es_el_del_disco_de_la_carpeta() throws Exception {
		try (WorkFolders folders = WorkFolders.open(dir, "disco-" + UUID.randomUUID(), System.err)) {
			assertThat(folders.freeBytes()).isPositive().isLessThanOrEqualTo(dir.toFile().getTotalSpace());
		}
	}
}
