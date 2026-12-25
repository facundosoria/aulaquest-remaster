package com.aulaquest.platform.infrastructure.files;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.platform.spi.files.DiskFile;
import com.aulaquest.platform.spi.files.FileReferences;
import com.aulaquest.platform.spi.files.FileStore;
import com.aulaquest.platform.spi.tenant.AllOrganizations;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * La limpieza nocturna, lo único que borra archivos por su cuenta: lo anotado como borrado hace más de 7 días, y lo que
 * ningún módulo usa ni tiene anotado en ninguna organización y se escribió hace más de 7 días.
 *
 * <p>Ante una duda no borra nada: si algo falla al preguntar, si no hay a quién preguntar, si falta en el disco algún
 * archivo en uso, o si la base no conoce ninguno de los que hay (la carpeta es otra, o la base).
 *
 * <p>Lo que ningún módulo conoce es casi nada en uso normal (una subida cortada entre el archivo y la fila). Si hay más
 * que {@link #unknownLimit}, no se borra ninguno de esos: es una base vieja, otra carpeta o un módulo que no contesta por
 * lo suyo. Lo anotado como borrado se sigue limpiando.
 */
@Component
public class FileCleanup {

	/** Lo que dura en el disco lo que ya no se usa: una copia de la base de ayer tiene que encontrar sus archivos. */
	static final Duration KEEP = Duration.ofDays(7);
	static final String CRON = "0 30 3 * * *";
	private static final int MAX_UNKNOWN = 20;

	private static final Logger log = LoggerFactory.getLogger(FileCleanup.class);

	private final FileStore store;
	private final Optional<AllOrganizations> organizations;
	private final List<FileReferences> modules;
	private final Clock clock;

	FileCleanup(FileStore store, Optional<AllOrganizations> organizations, List<FileReferences> modules, Clock clock) {
		this.store = store;
		this.organizations = organizations;
		this.modules = modules;
		this.clock = clock;
	}

	@Scheduled(cron = CRON)
	void nightly() {
		int deleted = run(clock.instant());
		if (deleted > 0) {
			log.info("Limpieza de archivos: {} borrados.", deleted);
		}
	}

	/** @return cuántos archivos borró */
	public int run(Instant now) {
		if (!store.available()) {
			return 0;
		}
		Known known;
		List<DiskFile> files;
		try {
			// Primero la base y después el disco: un archivo se escribe antes que su fila, así que todo lo que está en
			// uso al preguntar ya está en la carpeta.
			known = ask();
			files = store.files();
		}
		catch (RuntimeException failed) {
			log.error("No se limpian archivos: no se pudo saber qué está en uso.", failed);
			return 0;
		}
		Set<UUID> present = files.stream().map(DiskFile::id).collect(Collectors.toSet());
		long missing = known.inUse.stream().filter(id -> !present.contains(id)).count();
		if (missing > 0) {
			log.error("No se limpian archivos: faltan en la carpeta {} que se están usando. ¿Es la carpeta correcta?",
					missing);
			return 0;
		}
		long recognized = present.stream().filter(known::knows).count();
		if (recognized == 0) {
			log.warn("No se limpian archivos: la base no conoce ninguno de los {} de la carpeta.", present.size());
			return 0;
		}
		// Todos los desconocidos, también los recientes: contando solo los viejos, irían pasando el plazo de a pocos.
		long unknown = present.size() - recognized;
		boolean tooManyUnknown = unknown > unknownLimit(recognized);
		if (tooManyUnknown) {
			// Los ids son al azar: no dicen nada de nadie, y sin ellos no se sabe qué mirar.
			List<UUID> some = present.stream().filter(id -> !known.knows(id)).sorted().limit(MAX_UNKNOWN).toList();
			log.error("No se borran los {} archivos que la base no conoce: son demasiados. ¿La carpeta y la base son de "
					+ "la misma instalación y del mismo día? Algunos: {}", unknown, some);
		}
		Instant limit = now.minus(KEEP);
		store.deleteUnfinished(limit);
		int deleted = 0;
		Set<UUID> gone = new HashSet<>();
		List<UUID> strangers = new ArrayList<>();
		for (DiskFile file : files) {
			if (tooManyUnknown && !known.knows(file.id())) {
				continue;
			}
			Instant since = known.deleted.getOrDefault(file.id(), file.written());
			if (!known.inUse.contains(file.id()) && since.isBefore(limit) && delete(file.id())) {
				deleted++;
				gone.add(file.id());
				if (!known.knows(file.id())) {
					strangers.add(file.id());
				}
			}
		}
		// El tope es por noche: sin este aviso, un goteo de desconocidos se borraría sin que nadie lo note.
		if (!strangers.isEmpty()) {
			log.warn("Borrados {} archivos que la base no conocía: {}", strangers.size(), strangers);
		}
		// También lo anotado que ya no estaba: lo que dejó una limpieza cortada a la mitad.
		known.deleted.forEach((id, when) -> {
			if (when.isBefore(limit) && !present.contains(id)) {
				gone.add(id);
			}
		});
		forget(known, gone);
		return deleted;
	}

	/** Cuántos desconocidos se pueden borrar: 20 y no más del 1 % de los que la base conoce, con un mínimo de 1. */
	static long unknownLimit(long recognized) {
		return Math.max(1, Math.min(MAX_UNKNOWN, recognized / 100));
	}

	/** Un disco sin montar o perdido se nota al arrancar y no recién cuando alguien quiere bajar algo. */
	@EventListener(ApplicationReadyEvent.class)
	void warnIfLost() {
		try {
			if (looksLost()) {
				log.warn("La carpeta de archivos está vacía y la base tiene archivos: ¿está montado el disco?");
			}
		}
		catch (RuntimeException failed) {
			log.warn("No se pudo revisar la carpeta de archivos al arrancar.", failed);
		}
	}

	boolean looksLost() {
		return store.available() && store.files().isEmpty() && !ask().inUse.isEmpty();
	}

	/** Lo que dicen todos los módulos en todas las organizaciones; si una pregunta falla, falla todo. */
	private Known ask() {
		List<UUID> ids = organizations.map(AllOrganizations::ids).orElse(List.of());
		if (ids.isEmpty() || modules.isEmpty()) {
			throw new IllegalStateException("No hay a quién preguntar qué archivos se usan.");
		}
		Known known = new Known(new HashSet<>(), new HashMap<>(), new LinkedHashMap<>());
		for (UUID organization : ids) {
			for (FileReferences module : modules) {
				TenantScope.run(organization, () -> {
					known.inUse.addAll(module.inUse());
					Map<UUID, Instant> noted = module.deleted();
					noted.forEach((id, when) -> known.deleted.merge(id, when, (a, b) -> a.isAfter(b) ? a : b));
					known.notes.computeIfAbsent(organization, key -> new HashMap<>()).put(module, noted.keySet());
				});
			}
		}
		return known;
	}

	private boolean delete(UUID id) {
		try {
			store.delete(id);
			return true;
		}
		catch (RuntimeException failed) {
			// Queda anotado: la noche siguiente se intenta de nuevo.
			log.warn("No se pudo borrar el archivo {}: {}", id, failed.getClass().getName());
			return false;
		}
	}

	private void forget(Known known, Set<UUID> gone) {
		known.notes.forEach((organization, byModule) -> byModule.forEach((module, noted) -> {
			List<UUID> done = noted.stream().filter(gone::contains).toList();
			if (done.isEmpty()) {
				return;
			}
			try {
				TenantScope.run(organization, () -> module.forget(done));
			}
			catch (RuntimeException failed) {
				log.warn("No se pudieron sacar anotaciones de la organización {}.", organization, failed);
			}
		}));
	}

	private record Known(Set<UUID> inUse, Map<UUID, Instant> deleted,
			Map<UUID, Map<FileReferences, Set<UUID>>> notes) {

		boolean knows(UUID id) {
			return inUse.contains(id) || deleted.containsKey(id);
		}
	}
}
