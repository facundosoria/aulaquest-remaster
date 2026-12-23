package com.aulaquest.grader.archive;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FoldersTest {

	@TempDir
	Path dir;

	@Test
	void armar_un_proyecto_que_falla_borra_sin_seguir_enlaces() throws Exception {
		Path outside = Files.createDirectory(dir.resolve("ajena"));
		Path kept = Files.writeString(outside.resolve("notas"), "x");
		Path project = Files.createDirectories(dir.resolve("project/src")).getParent();
		Links.directory(project.resolve("src/enlace"), outside);

		ProjectAssembler.delete(project);

		assertThat(Files.exists(project, LinkOption.NOFOLLOW_LINKS)).isFalse();
		assertThat(kept).exists();
	}
}
