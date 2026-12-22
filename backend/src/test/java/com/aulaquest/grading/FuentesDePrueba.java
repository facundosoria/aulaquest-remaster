package com.aulaquest.grading;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import com.aulaquest.grading.spi.GradingSources;
import com.aulaquest.grading.spi.event.GradingFinished;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * El {@link GradingSources} de los tests, con el {@code requester} {@code prueba} (nunca {@code practical}: dos con el
 * mismo nombre frenan el arranque). Cada referencia se programa: su contenido, un tamaño (bytes {@code x}) o una falla
 * al abrir; la que nadie programó falla. Va en {@code PostgresTestConfiguration}.
 *
 * <p>Anota además los {@link GradingFinished} que llegan después del commit, como los recibiría quien encoló.
 */
public class FuentesDePrueba implements GradingSources {

	public static final String REQUESTER = "prueba";

	private final Map<String, Supplier<InputStream>> programadas = new ConcurrentHashMap<>();
	private final List<GradingFinished> terminados = new CopyOnWriteArrayList<>();

	@Override
	public String requester() {
		return REQUESTER;
	}

	@Override
	public InputStream open(String ref) throws IOException {
		Supplier<InputStream> programada = programadas.get(ref);
		if (programada == null) {
			throw new IOException("La referencia " + ref + " no está programada.");
		}
		InputStream abierta = programada.get();
		if (abierta == null) {
			throw new IOException("La referencia " + ref + " falla a propósito.");
		}
		return abierta;
	}

	public void contenido(String ref, byte[] bytes) {
		programadas.put(ref, () -> new ByteArrayInputStream(bytes));
	}

	/** {@code bytes} bytes {@code x}, sin tenerlos en memoria. */
	public void tamano(String ref, long bytes) {
		programadas.put(ref, () -> new Repetido(bytes));
	}

	public void falla(String ref) {
		programadas.put(ref, () -> null);
	}

	@TransactionalEventListener
	void anotar(GradingFinished terminado) {
		terminados.add(terminado);
	}

	public List<GradingFinished> terminadosDe(UUID jobId) {
		return terminados.stream().filter(t -> t.jobId().equals(jobId)).toList();
	}

	private static final class Repetido extends InputStream {

		private final long total;
		private long leidos;

		Repetido(long total) {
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
			int n = (int) Math.min(len, total - leidos);
			java.util.Arrays.fill(b, off, off + n, (byte) 'x');
			leidos += n;
			return n;
		}
	}
}
