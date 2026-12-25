package com.aulaquest.platform.infrastructure.files;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemKind;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.files.FileProblem;
import com.aulaquest.platform.spi.files.StoredFile;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiskFileStoreTest {

	private static final Consumer<Path> ANY = file -> { };
	private static final long GB = 1L << 30;

	@TempDir
	Path dir;

	@Test
	void guarda_con_su_propio_nombre_abre_igual_y_borra() throws IOException {
		DiskFileStore store = store();
		StoredFile stored = store.store(stream("abc"), 10,
				received -> assertThat(received.getParent()).isEqualTo(dir.resolve("tmp")));

		assertThat(stored.size()).isEqualTo(3);
		assertThat(stored.sha256()).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
		String name = stored.id().toString();
		assertThat(files()).containsExactly(dir.resolve(name.substring(0, 2)).resolve(name));
		try (InputStream in = store.open(stored.id())) {
			assertThat(in.readAllBytes()).asString().isEqualTo("abc");
		}
		store.delete(stored.id());
		store.delete(stored.id());
		assertThat(files()).isEmpty();
		is(() -> store.open(stored.id()), FileProblem.FILES_UNAVAILABLE);
	}

	@Test
	void el_tope_justo_entra_y_un_byte_mas_corta_sin_leer_el_resto() throws IOException {
		DiskFileStore store = store();
		int max = 200_000;
		assertThat(store.store(new ByteArrayInputStream(new byte[max]), max, ANY).size()).isEqualTo(max);

		var long_ = new ByteArrayInputStream(new byte[10 * max]);
		is(() -> store.store(long_, max, ANY), ProblemType.PAYLOAD_TOO_LARGE);
		assertThat(long_.available()).isGreaterThan(8 * max);
		is(() -> store.store(stream(""), max, ANY), ProblemType.VALIDATION_ERROR);
		assertThat(files()).hasSize(1);
	}

	@Test
	void lo_que_se_rechaza_o_se_corta_no_deja_nada() throws IOException {
		DiskFileStore store = store();
		assertThatThrownBy(() -> store.store(stream("<html>"), 100, file -> {
			throw new ProblemException(FileProblem.FILE_TYPE_NOT_ALLOWED, "no");
		})).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> store.store(stream("abc"), 100, file -> {
			throw new IllegalStateException("falla");
		})).isInstanceOf(IllegalStateException.class);
		InputStream cut = new InputStream() {
			private int sent;

			@Override
			public int read() throws IOException {
				if (sent++ >= 3) {
					throw new IOException("se cortó");
				}
				return 'a';
			}
		};
		is(() -> store.store(cut, 100, ANY), ProblemType.VALIDATION_ERROR);
		assertThat(files()).isEmpty();
	}

	@Test
	void con_menos_del_10_por_ciento_libre_no_se_sube_y_bajar_sigue() throws IOException {
		StoredFile stored = store().store(stream("abc"), 10, ANY);
		DiskFileStore full = new DiskFileStore(dir.toString(), root -> new DiskFileStore.Space(4 * GB + 99, 40 * GB));

		is(() -> full.store(stream("x"), 100, ANY), FileProblem.FILES_UNAVAILABLE);
		try (InputStream in = full.open(stored.id())) {
			assertThat(in.read()).isEqualTo('a');
		}
		var justo = new DiskFileStore(dir.toString(), root -> new DiskFileStore.Space(4 * GB + 100, 40 * GB));
		assertThat(justo.store(stream("x"), 100, ANY).size()).isOne();
	}

	@Test
	void en_un_disco_grande_alcanza_con_5_gb_libres() {
		var full = new DiskFileStore(dir.toString(), root -> new DiskFileStore.Space(5 * GB + 99, 1000 * GB));
		is(() -> full.store(stream("x"), 100, ANY), FileProblem.FILES_UNAVAILABLE);

		var justo = new DiskFileStore(dir.toString(), root -> new DiskFileStore.Space(5 * GB + 100, 1000 * GB));
		assertThat(justo.store(stream("x"), 100, ANY).size()).isOne();
	}

	@Test
	void sin_carpeta_o_si_no_se_puede_escribir_arranca_apagado() throws IOException {
		Path file = Files.writeString(dir.resolve("ocupado"), "x");
		Path missing = dir.resolve("sin-montar");
		for (String configured : new String[] { null, "", "  ", file.toString(), missing.toString() }) {
			DiskFileStore store = new DiskFileStore(configured, root -> new DiskFileStore.Space(GB, GB));
			assertThat(store.available()).isFalse();
			is(() -> store.store(stream("abc"), 10, ANY), FileProblem.FILES_UNAVAILABLE);
			is(() -> store.open(UUID.randomUUID()), FileProblem.FILES_UNAVAILABLE);
			is(() -> store.delete(UUID.randomUUID()), FileProblem.FILES_UNAVAILABLE);
		}
	}

	@Test
	void una_carpeta_que_no_existe_no_se_crea() {
		Path missing = dir.resolve("sin-montar");

		assertThat(new DiskFileStore(missing.toString(), root -> new DiskFileStore.Space(GB, GB)).available())
				.isFalse();
		assertThat(missing).doesNotExist();
	}

	@Test
	void una_falla_del_disco_al_subir_es_503_y_no_un_error_del_servidor() throws IOException {
		DiskFileStore store = store();
		is(() -> store.store(stream("abc"), 10, file -> {
			throw new UncheckedIOException(new IOException("No space left on device"));
		}), FileProblem.FILES_UNAVAILABLE);
		assertThat(files()).isEmpty();
		// La carpeta entera desaparece con la subida a medias: no se rehace.
		Path root = Files.createDirectory(dir.resolve("volumen"));
		var gone = new DiskFileStore(root.toString(), path -> new DiskFileStore.Space(GB, GB));
		is(() -> gone.store(stream("abc"), 10, received -> {
			try {
				Files.delete(received);
				Files.delete(received.getParent());
				Files.delete(root);
			}
			catch (IOException e) {
				throw new AssertionError(e);
			}
		}), FileProblem.FILES_UNAVAILABLE);
		assertThat(root).doesNotExist();
	}

	@Test
	void dos_subidas_que_estrenan_la_misma_subcarpeta_no_fallan() throws Exception {
		int uploads = 8;
		var sent = new AtomicInteger();
		// De a ocho, los ids empiezan igual: cada tanda estrena una subcarpeta.
		var store = new DiskFileStore(dir.toString(), root -> new DiskFileStore.Space(100 * GB, 100 * GB),
				() -> UUID.fromString("%02x000000-0000-4000-8000-%012x".formatted(
						sent.get() / uploads, sent.getAndIncrement())));
		ExecutorService threads = Executors.newFixedThreadPool(uploads);
		try {
			for (int round = 0; round < 200; round++) {
				// Las ocho llegan juntas a crear la subcarpeta.
				var barrier = new CyclicBarrier(uploads);
				Callable<StoredFile> upload = () -> store.store(stream("a"), 10, file -> {
					try {
						barrier.await(10, TimeUnit.SECONDS);
					}
					catch (Exception e) {
						throw new AssertionError(e);
					}
				});
				for (Future<StoredFile> done : threads.invokeAll(Collections.nCopies(uploads, upload))) {
					done.get();
				}
			}
		}
		finally {
			threads.shutdownNow();
		}
		assertThat(files()).hasSize(200 * uploads);
	}

	@Test
	void si_la_carpeta_desaparece_deja_de_estar_disponible() throws IOException {
		DiskFileStore store = store();
		Files.delete(dir.resolve("tmp"));

		assertThat(store.available()).isFalse();
		is(() -> store.store(stream("abc"), 10, ANY), FileProblem.FILES_UNAVAILABLE);
		assertThat(files()).isEmpty();
	}

	private DiskFileStore store() {
		return new DiskFileStore(dir.toString(), root -> new DiskFileStore.Space(100 * GB, 100 * GB));
	}

	private static InputStream stream(String content) {
		return new ByteArrayInputStream(content.getBytes());
	}

	private List<Path> files() throws IOException {
		try (Stream<Path> walk = Files.walk(dir)) {
			return walk.filter(Files::isRegularFile).toList();
		}
	}

	private static void is(ThrowingCallable call, ProblemKind type) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(type));
	}
}
