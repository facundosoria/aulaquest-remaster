package com.aulaquest.grading.domain.rules;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BoundedCopyTest {

	private static final long DIEZ_MIB = BoundedCopy.MAX_SOURCE_BYTES;

	@Test
	void diez_mib_justos_se_copian_enteros() throws IOException {
		ByteArrayOutputStream salida = new ByteArrayOutputStream();

		BoundedCopy.Result copia = BoundedCopy.copy(new Bytes(DIEZ_MIB), salida, DIEZ_MIB);

		assertThat(copia.exceeded()).isFalse();
		assertThat(copia.bytes()).isEqualTo(DIEZ_MIB);
		assertThat(salida.size()).isEqualTo((int) DIEZ_MIB);
	}

	@Test
	void diez_mib_y_un_byte_se_cortan_en_el_tope() throws IOException {
		ByteArrayOutputStream salida = new ByteArrayOutputStream();
		Bytes entrada = new Bytes(DIEZ_MIB + 1);

		BoundedCopy.Result copia = BoundedCopy.copy(entrada, salida, DIEZ_MIB);

		assertThat(copia.exceeded()).isTrue();
		assertThat(salida.size()).isEqualTo((int) DIEZ_MIB);
		assertThat(entrada.leidos).isEqualTo(DIEZ_MIB + 1);
	}

	@Test
	void un_flujo_sin_fin_deja_de_leerse_en_el_tope_mas_uno() throws IOException {
		Bytes infinito = new Bytes(Long.MAX_VALUE);

		BoundedCopy.Result copia = BoundedCopy.copy(infinito, new ByteArrayOutputStream(), 1024);

		assertThat(copia.exceeded()).isTrue();
		assertThat(infinito.leidos).isEqualTo(1025);
	}

	@Test
	void un_flujo_vacio_copia_cero() throws IOException {
		assertThat(BoundedCopy.copy(new Bytes(0), new ByteArrayOutputStream(), DIEZ_MIB))
				.isEqualTo(new BoundedCopy.Result(0, false));
	}

	/** Un flujo de {@code total} bytes que lee de a pedazos y cuenta lo que entregó. */
	private static final class Bytes extends InputStream {

		private final long total;
		private long leidos;

		Bytes(long total) {
			this.total = total;
		}

		@Override
		public int read() {
			if (leidos >= total) {
				return -1;
			}
			leidos++;
			return 'x';
		}

		@Override
		public int read(byte[] b, int off, int len) {
			if (leidos >= total) {
				return -1;
			}
			int n = (int) Math.min(Math.min(len, 8_192), total - leidos);
			java.util.Arrays.fill(b, off, off + n, (byte) 'x');
			leidos += n;
			return n;
		}
	}
}
