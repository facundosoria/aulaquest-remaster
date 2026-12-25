package com.aulaquest.platform.infrastructure.files;

import com.aulaquest.platform.spi.files.FileStore;
import com.aulaquest.testsupport.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** Sin la carpeta configurada la aplicación arranca, con los archivos apagados. */
@IntegrationTest
class ArchivosApagadosIT {

	private final FileStore files;

	@Autowired
	ArchivosApagadosIT(FileStore files) {
		this.files = files;
	}

	@Test
	void la_aplicacion_arranca_sin_carpeta_de_archivos() {
		assertThat(files.available()).isFalse();
	}
}
