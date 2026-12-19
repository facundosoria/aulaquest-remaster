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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Los módulos son los del plan y cada uno tiene sus cinco paquetes, aunque estén vacíos. */
class ModuleStructureTest {

	/** Agregar o quitar un módulo es una decisión de arquitectura: se cambia acá a propósito. */
	private static final Set<String> MODULES = Set.of(
			"platform", "identity", "administration", "reporting", "courses", "challenges", "theoretical",
			"practical", "grading", "economy", "market", "roadmap", "community", "notifications", "chat", "ai");

	private static final Set<String> LAYERS = Set.of("spi", "api", "application", "domain", "infrastructure");

	private static final Pattern MIGRATION = Pattern.compile("V\\d{12}__[a-z0-9_]+\\.sql");

	/**
	 * El nombre de lo que una migración crea, cambia, borra o renombra: tablas, vistas, secuencias y
	 * la tabla de un índice. Los casos que tiene que ver están en {@link #la_regla_ve_cada_forma_de_ddl}.
	 */
	private static final Pattern TABLE_IN_DDL = Pattern.compile(
			"(?is)\\b(?:create(?:\\s+(?:or\\s+replace|global|local|temp|temporary|unlogged|materialized))*"
					+ "\\s+(?:table|view|sequence)"
					+ "|(?:alter|drop)\\s+(?:materialized\\s+)?(?:table|view|sequence)"
					+ "|create\\s+(?:unique\\s+)?index\\b[^;]*?\\bon"
					+ "|rename\\s+to)"
					+ "\\s+(?:if\\s+(?:not\\s+)?exists\\s+)?(?:only\\s+)?(?:\"?[a-zA-Z0-9_]+\"?\\.)?\"?([a-zA-Z0-9_]+)");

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

	/** La regla de abajo vale lo que ve este patrón: cada forma nueva de DDL se suma acá primero. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"CREATE TABLE courses_x (id uuid) | courses_x",
			"create table if not exists courses_x (id uuid) | courses_x",
			"CREATE UNLOGGED TABLE courses_x (id uuid) | courses_x",
			"CREATE TEMP TABLE courses_x (id uuid) | courses_x",
			"CREATE TABLE public.courses_x (id uuid) | courses_x",
			"CREATE TABLE \"courses_x\" (id uuid) | courses_x",
			"ALTER TABLE ONLY courses_x ADD COLUMN a int | courses_x",
			"DROP TABLE IF EXISTS courses_x | courses_x",
			"ALTER TABLE identity_account RENAME TO courses_account | identity_account,courses_account",
			"CREATE VIEW courses_v AS SELECT 1 | courses_v",
			"CREATE OR REPLACE VIEW courses_v AS SELECT 1 | courses_v",
			"CREATE MATERIALIZED VIEW courses_v AS SELECT 1 | courses_v",
			"CREATE SEQUENCE courses_seq | courses_seq",
			"CREATE UNIQUE INDEX identity_x_key ON courses_x (a) WHERE b IS NULL | courses_x",
			"ALTER TABLE identity_account RENAME COLUMN a TO b | identity_account",
	})
	void la_regla_ve_cada_forma_de_ddl(String sql, String expected) {
		assertThat(tablesIn(sql)).containsExactly(expected.split(","));
	}

	private static List<String> tablesIn(String sql) {
		return TABLE_IN_DDL.matcher(sql.replaceAll("--[^\\n]*", "")).results()
				.map(match -> match.group(1).toLowerCase()).toList();
	}

	/** Una migración solo crea, cambia, borra o renombra tablas, vistas y secuencias de su módulo. */
	@Test
	void cada_migracion_toca_solo_tablas_de_su_modulo() throws IOException {
		Path migrations = sources.migrationsDir();
		try (Stream<Path> files = Files.walk(migrations)) {
			for (Path file : files.filter(Files::isRegularFile).toList()) {
				String module = migrations.relativize(file).getName(0).toString();
				assertThat(tablesIn(Files.readString(file)))
						.as("%s: una tabla de %s se llama %s_<algo>", migrations.relativize(file), module, module)
						.allMatch(table -> table.startsWith(module + "_"));
			}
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
