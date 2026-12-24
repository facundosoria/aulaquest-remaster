package com.aulaquest.platform.infrastructure.files;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.aulaquest.platform.spi.files.FileReferences;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class FileCleanupTest {

	private static final Instant NOW = Instant.parse("2027-03-10T03:30:00Z");
	private static final UUID ONE = UUID.randomUUID();
	private static final UUID OTHER = UUID.randomUUID();

	@TempDir
	Path dir;

	private final Module module = new Module();

	@Test
	void borra_lo_anotado_y_lo_de_nadie_pasados_los_siete_dias_y_nada_en_uso() throws IOException {
		UUID used = save(60);
		UUID usedByTheOther = save(60);
		UUID deletedToday = save(60);
		UUID deletedLongAgo = save(60);
		UUID orphan = save(8);
		UUID recentOrphan = save(6);
		module.use(ONE, used);
		module.use(OTHER, usedByTheOther);
		module.delete(ONE, deletedToday, NOW);
		module.delete(OTHER, deletedLongAgo, NOW.minus(Duration.ofDays(8)));
		Path unfinished = leftover("subida-1", 8);
		Path recent = leftover("subida-2", 6);
		Path foreign = Files.createDirectories(dir.resolve("zz")).resolve("apuntes.txt");
		Files.writeString(foreign, "ajeno");
		age(foreign, 90);

		assertThat(cleanup().run(NOW)).isEqualTo(2);

		assertThat(stored()).containsExactlyInAnyOrder(used, usedByTheOther, deletedToday, recentOrphan);
		assertThat(module.deleted.get(ONE)).containsOnlyKeys(deletedToday);
		assertThat(module.deleted.get(OTHER)).isEmpty();
		assertThat(unfinished).doesNotExist();
		assertThat(recent).exists();
		assertThat(foreign).exists();
		assertThat(orphan).isNotNull();

		// A los 6 días de borrado sigue; a los 8 no está.
		cleanup().run(NOW.plus(Duration.ofDays(6)));
		assertThat(stored()).contains(deletedToday);
		cleanup().run(NOW.plus(Duration.ofDays(8)));
		assertThat(stored()).containsExactlyInAnyOrder(used, usedByTheOther);
	}

	@Test
	void si_una_pregunta_falla_o_no_hay_organizaciones_no_borra_nada() throws IOException {
		UUID used = save(60);
		UUID orphan = save(60);
		module.use(ONE, used);
		leftover("subida-1", 60);

		module.failing = OTHER;
		assertThat(cleanup().run(NOW)).isZero();
		assertThat(cleanup(List.of(), List.of(module)).run(NOW)).isZero();
		// Sin nadie que diga cuáles son las organizaciones, tampoco.
		assertThat(new FileCleanup(store(), Optional.empty(), List.of(module), Clock.fixed(NOW, ZoneOffset.UTC))
				.run(NOW)).isZero();
		module.failing = null;
		assertThat(cleanup(List.of(ONE, OTHER), List.of()).run(NOW)).isZero();

		assertThat(stored()).containsExactlyInAnyOrder(used, orphan);
		assertThat(dir.resolve("tmp").resolve("subida-1")).exists();
	}

	@Test
	void si_falta_un_archivo_en_uso_la_carpeta_es_sospechosa_y_no_borra_nada() throws IOException {
		UUID used = save(60);
		UUID orphan = save(60);
		module.use(ONE, used);
		module.use(OTHER, UUID.randomUUID());

		assertThat(cleanup().run(NOW)).isZero();

		assertThat(stored()).containsExactlyInAnyOrder(used, orphan);
	}

	@Test
	void si_la_base_no_conoce_ninguno_no_borra_nada() throws IOException {
		UUID orphan = save(60);
		assertThat(cleanup().run(NOW)).isZero();
		// Tampoco si solo tiene anotado algo que no está acá.
		module.delete(ONE, UUID.randomUUID(), NOW.minus(Duration.ofDays(30)));
		assertThat(cleanup().run(NOW)).isZero();

		assertThat(stored()).containsExactly(orphan);
		assertThat(module.deleted.get(ONE)).hasSize(1);
	}

	@Test
	void lo_que_dejo_una_limpieza_cortada_se_termina_la_noche_siguiente() throws IOException {
		module.use(ONE, save(60));
		UUID alreadyGone = UUID.randomUUID();
		module.delete(ONE, alreadyGone, NOW.minus(Duration.ofDays(8)));

		cleanup().run(NOW);

		assertThat(module.deleted.get(ONE)).isEmpty();
	}

	@Test
	void al_arrancar_nota_una_carpeta_vacia_con_archivos_en_la_base() throws IOException {
		assertThat(cleanup().looksLost()).isFalse();
		module.use(OTHER, UUID.randomUUID());
		assertThat(cleanup().looksLost()).isTrue();
		save(1);
		assertThat(cleanup().looksLost()).isFalse();
	}

	private FileCleanup cleanup() {
		return cleanup(List.of(ONE, OTHER), List.of(module));
	}

	private FileCleanup cleanup(List<UUID> organizations, List<FileReferences> modules) {
		return new FileCleanup(store(), Optional.of(() -> organizations), modules, Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private DiskFileStore store() {
		return new DiskFileStore(dir.toString(), root -> new DiskFileStore.Space(1L << 40, 1L << 40));
	}

	private UUID save(int daysAgo) throws IOException {
		UUID id = store().store(new ByteArrayInputStream(new byte[] { 1 }), 10, file -> { }).id();
		age(dir.resolve(id.toString().substring(0, 2)).resolve(id.toString()), daysAgo);
		return id;
	}

	private Path leftover(String name, int daysAgo) throws IOException {
		store();
		Path file = Files.writeString(dir.resolve("tmp").resolve(name), "x");
		age(file, daysAgo);
		return file;
	}

	private static void age(Path file, int days) throws IOException {
		Files.setLastModifiedTime(file, FileTime.from(NOW.minus(Duration.ofDays(days))));
	}

	private Set<UUID> stored() {
		return new HashSet<>(store().files().stream().map(file -> file.id()).toList());
	}

	/** Un módulo en memoria, que contesta por la organización del hilo. */
	private static final class Module implements FileReferences {

		private final Map<UUID, Set<UUID>> used = new HashMap<>();
		private final Map<UUID, Map<UUID, Instant>> deleted = new HashMap<>();
		private UUID failing;

		void use(UUID organization, UUID file) {
			used.computeIfAbsent(organization, key -> new HashSet<>()).add(file);
		}

		void delete(UUID organization, UUID file, Instant when) {
			deleted.computeIfAbsent(organization, key -> new HashMap<>()).put(file, when);
		}

		private UUID organization() {
			UUID organization = TenantScope.current().orElseThrow();
			if (organization.equals(failing)) {
				throw new IllegalStateException("la base no contesta");
			}
			return organization;
		}

		@Override
		public Set<UUID> inUse() {
			return used.getOrDefault(organization(), Set.of());
		}

		@Override
		public Map<UUID, Instant> deleted() {
			return Map.copyOf(deleted.getOrDefault(organization(), Map.of()));
		}

		@Override
		public void forget(Collection<UUID> ids) {
			ids.forEach(deleted.get(organization())::remove);
		}
	}
}
