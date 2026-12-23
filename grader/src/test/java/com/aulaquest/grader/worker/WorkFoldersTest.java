package com.aulaquest.grader.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.aulaquest.grader.archive.Links;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkFoldersTest {

	@TempDir
	Path dir;

	@Test
	void al_abrir_borra_los_trabajos_que_quedaron_y_nada_mas() throws Exception {
		Path left;
		try (WorkFolders folders = WorkFolders.open(dir, "uno", System.err)) {
			left = folders.create(UUID.randomUUID());
			Files.createDirectories(left.resolve("project/src"));
			Files.writeString(left.resolve("project/src/Main.java"), "x");
		}
		Path other = Files.writeString(dir.resolve("aulaquest-grader-uno-jobs/notas"), "no es un trabajo");

		WorkFolders.open(dir, "uno", System.err).close();

		assertThat(left).doesNotExist();
		assertThat(other).exists();
	}

	@Test
	void dos_workers_distintos_no_se_barren_y_con_el_mismo_id_el_segundo_no_arranca() throws Exception {
		try (WorkFolders first = WorkFolders.open(dir, "uno", System.err)) {
			Path running = first.create(UUID.randomUUID());

			WorkFolders.open(dir, "dos", System.err).close();
			assertThat(running).exists();
			assertThatExceptionOfType(IOException.class).isThrownBy(() -> WorkFolders.open(dir, "uno", System.err))
					.withMessageContaining("Ya hay un worker");
			assertThat(running).exists();
		}
	}

	@Test
	void borrar_un_trabajo_no_sigue_enlaces_ni_junturas() throws Exception {
		Path outside = Files.createDirectory(dir.resolve("ajena"));
		Path kept = Files.writeString(outside.resolve("notas"), "x");
		Path inside;
		try (WorkFolders folders = WorkFolders.open(dir, "uno", System.err)) {
			inside = folders.create(UUID.randomUUID());
			Links.directory(inside.resolve("enlace"), outside);
			folders.delete(inside);
			assertThat(inside).doesNotExist();
			assertThat(kept).exists();

			inside = folders.create(UUID.randomUUID());
			Links.directory(inside.resolve("enlace"), outside);
		}
		// Lo que quedó de una vida anterior, y una juntura con nombre de trabajo.
		Path disguised = dir.resolve("aulaquest-grader-uno-jobs/job-disfrazado");
		Links.directory(disguised, outside);

		WorkFolders.open(dir, "uno", System.err).close();

		assertThat(inside).doesNotExist();
		assertThat(Files.exists(disguised, LinkOption.NOFOLLOW_LINKS)).isFalse();
		assertThat(kept).exists();
	}

	@Test
	void si_su_carpeta_es_un_enlace_no_arranca() throws Exception {
		Path outside = Files.createDirectory(dir.resolve("ajena"));
		Path kept = Files.createDirectory(outside.resolve("job-ajeno"));
		Links.directory(dir.resolve("aulaquest-grader-uno-jobs"), outside);

		assertThatExceptionOfType(IOException.class).isThrownBy(() -> WorkFolders.open(dir, "uno", System.err));

		assertThat(kept).exists();
	}

	@Test
	void sin_poder_escribir_sin_lugar_o_sin_la_carpeta_no_sirve() throws Exception {
		AtomicLong free = new AtomicLong(WorkFolders.MIN_FREE_BYTES);
		Path root = dir.resolve("aulaquest-grader-uno-jobs");
		WorkFolders folders = WorkFolders.open(dir, "uno", System.err, path -> free.get());
		try {
			folders.check();
			try (var paths = Files.list(root)) {
				assertThat(paths.map(path -> path.getFileName().toString())).containsExactly("lock");
			}

			free.decrementAndGet();
			assertThatExceptionOfType(IOException.class).isThrownBy(folders::check).withMessageContaining("lugar");
			free.incrementAndGet();

			Unwritable closed = new Unwritable(root);
			try {
				assertThatExceptionOfType(IOException.class).isThrownBy(folders::check)
						.withMessageContaining("escribir");
			} finally {
				closed.restore();
			}
			folders.check();
		} finally {
			folders.close();
		}

		// Como un limpiador de /tmp. Con el candado ya suelto: Windows no deja borrar un archivo tomado.
		Files.delete(root.resolve("lock"));
		Files.delete(root);
		assertThatExceptionOfType(IOException.class).isThrownBy(folders::check).withMessageContaining("no existe");

		// Y si en su lugar aparece un enlace a una carpeta donde sí se puede escribir, tampoco.
		Links.directory(root, Files.createDirectory(dir.resolve("otra")));
		assertThatExceptionOfType(IOException.class).isThrownBy(folders::check).withMessageContaining("no existe");
	}

	/** {@code worker.id} admite puntos: sin el prefijo, ".." barrería la carpeta de al lado. */
	@Test
	void un_id_de_puntos_no_sale_de_la_carpeta_temporal() throws Exception {
		Path temporary = Files.createDirectory(dir.resolve("tmp"));
		Path outside = Files.createDirectory(dir.resolve("job-ajeno"));

		try (WorkFolders folders = WorkFolders.open(temporary, "..", System.err)) {
			assertThat(outside).exists();
			assertThat(folders.create(UUID.randomUUID()).toRealPath()).startsWith(temporary.toRealPath());
		}
	}
}
