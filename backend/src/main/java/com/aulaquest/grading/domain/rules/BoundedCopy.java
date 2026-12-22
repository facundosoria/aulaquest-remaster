package com.aulaquest.grading.domain.rules;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Copia un flujo contando bytes y corta al pasar el tope: escribe hasta {@code limit} bytes y, si del otro lado hay
 * uno más, deja de leer y avisa. Es lo que pasa del archivo de quien encoló al worker: hasta 10 MiB cada uno
 * ({@code services/sandbox/api/.../grading/adapter/github/GitHubProperties.java:29}).
 */
public final class BoundedCopy {

	/** El código y las pruebas, cada uno. */
	public static final long MAX_SOURCE_BYTES = 10L * 1024 * 1024;

	private static final int BUFFER = 64 * 1024;

	private BoundedCopy() {
	}

	/** @param exceeded había más de {@code limit} bytes; se escribieron exactamente {@code limit} */
	public record Result(long bytes, boolean exceeded) {
	}

	public static Result copy(InputStream in, OutputStream out, long limit) throws IOException {
		byte[] buffer = new byte[BUFFER];
		long copied = 0;
		while (copied < limit) {
			int read = in.read(buffer, 0, (int) Math.min(buffer.length, limit - copied));
			if (read < 0) {
				return new Result(copied, false);
			}
			out.write(buffer, 0, read);
			copied += read;
		}
		// Justo en el tope: se mira si queda un byte más, sin escribirlo.
		return new Result(copied, in.read() >= 0);
	}
}
