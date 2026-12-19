package com.aulaquest.architecture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.aulaquest.testsupport.SourceTree;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Los módulos son los del plan y cada uno tiene sus cinco paquetes, aunque estén vacíos. */
class ModuleStructureTest {

	/** Agregar o quitar un módulo es una decisión de arquitectura: se cambia acá a propósito. */
	private static final Set<String> MODULES = Set.of(
			"platform", "identity", "administration", "reporting", "courses", "challenges", "theoretical",
			"practical", "grading", "economy", "market", "roadmap", "community", "notifications", "chat", "ai");

	private static final Set<String> LAYERS = Set.of("spi", "api", "application", "domain", "infrastructure");

	private static final Pattern MIGRATION = Pattern.compile("V\\d{12}__[a-z0-9_]+\\.sql");

	private final SourceTree sources = SourceTree.ofProject();

	@Test
	void los_modulos_son_los_del_plan() {
		assertThat(sources.modules()).containsExactlyInAnyOrderElementsOf(MODULES);
	}

	@Test
	void cada_modulo_tiene_exactamente_sus_cinco_paquetes() throws IOException {
		for (String module : MODULES) {
			try (Stream<Path> children = Files.list(sources.modulesDir().resolve(module))) {
				assertThat(children.filter(Files::isDirectory).map(dir -> dir.getFileName().toString()))
						.as("paquetes de %s", module)
						.containsExactlyInAnyOrderElementsOf(LAYERS);
			}
		}
	}

	@Test
	void ningun_codigo_vive_fuera_de_una_capa() throws IOException {
		try (Stream<Path> files = Files.walk(sources.modulesDir())) {
			List<Path> sueltos = files.filter(Files::isRegularFile)
					.map(sources.modulesDir()::relativize)
					.filter(file -> file.getNameCount() < 3)
					.filter(file -> !file.getFileName().toString().equals("package-info.java"))
					.filter(file -> !file.toString().equals("AulaQuestApplication.java"))
					.toList();
			assertThat(sueltos).isEmpty();
		}
	}

	/** Una carpeta por módulo dueño y versiones con fecha: dos ramas en paralelo no chocan. */
	@Test
	void cada_migracion_esta_en_la_carpeta_de_su_modulo() throws IOException {
		Path migrations = sources.migrationsDir();
		try (Stream<Path> files = Files.walk(migrations)) {
			List<Path> all = files.filter(Files::isRegularFile).map(migrations::relativize).toList();

			assertThat(all).isNotEmpty().allSatisfy(file -> {
				assertThat(file.getNameCount()).as("%s: va en db/migration/<modulo>/", file).isEqualTo(2);
				assertThat(MODULES).as("%s: carpeta de un módulo", file).contains(file.getName(0).toString());
				assertThat(file.getFileName().toString())
						.as("%s: V<AAAAMMDDHHMM>__<descripcion>.sql", file).matches(MIGRATION);
			});
			assertThat(all.stream().map(file -> file.getFileName().toString().substring(0, 13)))
					.as("versiones de migración").doesNotHaveDuplicates();
		}
	}
}
