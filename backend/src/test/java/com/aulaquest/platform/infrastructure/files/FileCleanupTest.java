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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.platform.spi.files.DiskFile;
import com.aulaquest.platform.spi.files.FileReferences;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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
		// Dos desconocidos se borran solo si la base conoce al menos 200.
		List<UUID> others = write(200, 60);
		others.forEach(id -> module.use(ONE, id));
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

		assertThat(stored()).contains(used, usedByTheOther, deletedToday, recentOrphan).containsAll(others)
				.hasSize(4 + others.size());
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
		assertThat(stored()).contains(used, usedByTheOther).hasSize(2 + others.size());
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
	void una_base_con_un_solo_archivo_propio_no_se_lleva_la_carpeta_de_otra_instalacion() throws IOException {
		List<UUID> foreign = write(50, 30);
		module.use(ONE, save(30));

		assertThat(cleanup().run(NOW)).isZero();

		assertThat(stored()).containsAll(foreign).hasSize(51);
	}

	@Test
	void una_base_restaurada_de_hace_diez_dias_no_borra_lo_subido_despues() throws IOException {
		write(100, 30).forEach(id -> module.use(ONE, id));
		// Uno ya pasó los 7 días y el resto todavía no: se cuentan todos, o se irían de a pocos por noche.
		List<UUID> later = new ArrayList<>(write(1, 9));
		later.addAll(write(19, 2));

		assertThat(cleanup().run(NOW)).isZero();

		assertThat(stored()).containsAll(later).hasSize(120);
	}

	@Test
	void un_modulo_que_no_contesta_por_lo_suyo_no_lo_pierde_y_lo_anotado_se_limpia_igual() throws IOException {
		List<UUID> forgotten = write(30, 30);
		module.use(ONE, save(30));
		UUID deleted = save(30);
		module.delete(OTHER, deleted, NOW.minus(Duration.ofDays(8)));

		assertThat(cleanup().run(NOW)).isOne();

		assertThat(stored()).containsAll(forgotten).hasSize(31).doesNotContain(deleted);
		assertThat(module.deleted.get(OTHER)).isEmpty();
	}

	@Test
	void el_tope_de_desconocidos_es_el_1_por_ciento_hasta_20_y_al_menos_1() {
		assertThat(Stream.of(1L, 199L, 200L, 1_999L, 2_000L, 1_000_000L).map(FileCleanup::unknownLimit))
				.containsExactly(1L, 1L, 2L, 19L, 20L, 20L);
	}

	@Test
	void el_tope_justo_de_desconocidos_se_borra_y_con_uno_mas_no_se_borra_ninguno() throws IOException {
		write(2_000, 60).forEach(id -> module.use(ONE, id));
		write(20, 8);
		assertThat(cleanup().run(NOW)).isEqualTo(20);

		write(21, 8);
		assertThat(cleanup().run(NOW)).isZero();
		assertThat(stored()).hasSize(2_021);
	}

	@Test
	void lo_anotado_que_sigue_en_uso_no_se_borra() throws IOException {
		UUID shared = save(60);
		module.use(ONE, shared);
		module.delete(OTHER, shared, NOW.minus(Duration.ofDays(30)));

		assertThat(cleanup().run(NOW)).isZero();

		assertThat(stored()).containsExactly(shared);
		assertThat(module.deleted.get(OTHER)).containsOnlyKeys(shared);
	}

	@Test
	void una_subcarpeta_que_es_un_enlace_no_se_recorre() throws Exception {
		module.use(ONE, save(30));
		Path outside = Files.createDirectory(dir.resolve("afuera"));
		UUID foreign = UUID.fromString("ab000000-0000-4000-8000-000000000000");
		age(Files.writeString(outside.resolve(foreign.toString()), "x"), 30);
		assumeTrue(link(dir.resolve("ab"), outside), "Este sistema no deja crear enlaces");

		assertThat(cleanup().run(NOW)).isZero();

		assertThat(outside.resolve(foreign.toString())).exists();
		assertThat(store().files()).extracting(DiskFile::id).doesNotContain(foreign);
	}

	@Test
	void al_borrar_un_desconocido_el_log_dice_cual() throws IOException {
		UUID used = save(30);
		module.use(ONE, used);
		UUID deleted = save(30);
		module.delete(ONE, deleted, NOW.minus(Duration.ofDays(8)));
		UUID orphan = save(30);

		List<ILoggingEvent> log = logged(() -> cleanup().run(NOW));

		assertThat(log).filteredOn(event -> event.getLevel() == Level.WARN)
				.extracting(ILoggingEvent::getFormattedMessage)
				.anySatisfy(message -> assertThat(message).contains(orphan.toString())
						.doesNotContain(used.toString(), deleted.toString()));
	}

	@Test
	void cuando_frena_el_error_dice_cuantos_son_y_hasta_20_ids() throws IOException {
		module.use(ONE, save(30));
		List<UUID> orphans = write(25, 30);

		List<ILoggingEvent> log = logged(() -> cleanup().run(NOW));

		String error = log.stream().filter(event -> event.getLevel() == Level.ERROR)
				.map(ILoggingEvent::getFormattedMessage)
				.filter(message -> orphans.stream().anyMatch(id -> message.contains(id.toString())))
				.findFirst().orElseThrow();
		assertThat(error).contains("los 25 archivos");
		assertThat(orphans).filteredOn(id -> error.contains(id.toString())).hasSize(20);
	}

	/** Lo que escribe la limpieza mientras corre. */
	private static List<ILoggingEvent> logged(Runnable action) {
		var logger = (Logger) LoggerFactory.getLogger(FileCleanup.class);
		var appender = new ListAppender<ILoggingEvent>();
		appender.start();
		logger.addAppender(appender);
		try {
			action.run();
		}
		finally {
			logger.detachAppender(appender);
		}
		return List.copyOf(appender.list);
	}

	/** Enlace simbólico; en Windows sin ese permiso, una unión, que se crea sin él. */
	private static boolean link(Path link, Path target) throws InterruptedException, IOException {
		try {
			Files.createSymbolicLink(link, target);
			return true;
		}
		catch (IOException | UnsupportedOperationException denied) {
			if (!System.getProperty("os.name").startsWith("Windows")) {
				return false;
			}
			return new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
					.redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0;
		}
	}

	/** Muchos archivos de una, sin pasar por {@code store}, que fuerza cada uno a disco. */
	private List<UUID> write(int count, int daysAgo) throws IOException {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			UUID id = UUID.randomUUID();
			Path folder = Files.createDirectories(dir.resolve(id.toString().substring(0, 2)));
			age(Files.createFile(folder.resolve(id.toString())), daysAgo);
			ids.add(id);
		}
		return ids;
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
