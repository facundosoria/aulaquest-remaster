package com.aulaquest.practical.domain.rules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Los topes de un guardado (spec, "Espacio de trabajo del alumno"; criterio 14). Lo que no cumple es 400
 * {@code validation-error} y no hay commit.
 *
 * <ul>
 *   <li>Entre los archivos que se escriben y los que se borran, de 1 a 100 rutas, cada una un {@link WorkspacePath}
 *       y ninguna repetida (tampoco una que se escribe y se borra a la vez). Dos rutas que solo cambian en mayúsculas
 *       son distintas, como en Git.</li>
 *   <li>Ninguna ruta del pedido es la carpeta de otra ({@code a} con {@code a/b}), entre escritas y borradas: un árbol
 *       de Git no tiene un archivo y una carpeta con el mismo nombre. Cambiar un archivo por una carpeta son dos
 *       guardados.</li>
 *   <li>Cada archivo, hasta 1 MiB, y entre todos hasta 4 MiB, contados en bytes UTF-8 del contenido. El contenido
 *       tiene que estar bien formado (sin mitades sueltas de un par sustituto): al pasar a UTF-8 se cambiarían por
 *       {@code ?}, y lo que se mide tiene que ser lo que se guarda. Vacío vale: es un archivo vacío.</li>
 * </ul>
 *
 * <i>Cambia:</i> el viejo no tenía topes al guardar: la lista de archivos solo pedía no estar vacía
 * ({@code services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/workspace/web/dto/WorkspaceSyncRequest.java:15})
 * y el contenido, no ser nulo ({@code .../workspace/web/dto/WorkspaceFilePayload.java:16-18}). Los de tamaño son los
 * de su lectura ({@code .../workspace/infrastructure/git/WorkspaceGitProperties.java:23-29}).
 */
public final class SaveLimits {

	public static final int MAX_PATHS = 100;
	public static final int MAX_FILE_BYTES = 1024 * 1024;
	public static final int MAX_TOTAL_BYTES = 4 * 1024 * 1024;

	private SaveLimits() {
	}

	/** Un archivo tal como llega. */
	public record FileInput(String path, String content) {
	}

	/** @param bytes los del contenido en UTF-8 */
	public record CheckedFile(WorkspacePath path, String content, int bytes) {
	}

	public record CheckedSave(List<CheckedFile> files, List<WorkspacePath> deleted) {
	}

	public static CheckedSave check(List<FileInput> files, List<String> deleted) {
		List<FileInput> written = files == null ? List.of() : files;
		List<String> removed = deleted == null ? List.of() : deleted;
		// Primero la cantidad: no se revisa ruta por ruta lo que no va a entrar.
		int paths = written.size() + removed.size();
		if (paths < 1 || paths > MAX_PATHS) {
			throw Texts.invalid("Un guardado lleva de 1 a " + MAX_PATHS + " archivos entre los que cambia y los que borra.");
		}
		Set<String> seen = new HashSet<>();
		List<CheckedFile> checkedFiles = new ArrayList<>(written.size());
		long total = 0;
		for (FileInput file : written) {
			if (file == null) {
				throw Texts.invalid("Un archivo vino vacío.");
			}
			WorkspacePath path = once(file.path(), seen);
			int bytes = bytes(file.content());
			total += bytes;
			if (total > MAX_TOTAL_BYTES) {
				throw Texts.invalid("Un guardado lleva como mucho " + MAX_TOTAL_BYTES + " bytes entre todos sus archivos.");
			}
			checkedFiles.add(new CheckedFile(path, file.content(), bytes));
		}
		List<WorkspacePath> checkedDeleted = new ArrayList<>(removed.size());
		for (String path : removed) {
			checkedDeleted.add(once(path, seen));
		}
		requireNoneIsFolderOfAnother(seen);
		return new CheckedSave(List.copyOf(checkedFiles), List.copyOf(checkedDeleted));
	}

	private static WorkspacePath once(String raw, Set<String> seen) {
		WorkspacePath path = WorkspacePath.parse(raw);
		if (!seen.add(path.value())) {
			throw Texts.invalid("Una ruta está repetida en el guardado.");
		}
		return path;
	}

	/** Cada ruta ya pasó el parser: a lo sumo 32 niveles, así que son pocas búsquedas. */
	private static void requireNoneIsFolderOfAnother(Set<String> paths) {
		for (String path : paths) {
			for (int slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) {
				if (paths.contains(path.substring(0, slash))) {
					throw Texts.invalid("Una ruta del guardado es la carpeta de otra.");
				}
			}
		}
	}

	private static int bytes(String content) {
		if (content == null) {
			throw Texts.invalid("Falta el contenido de un archivo.");
		}
		// Cada carácter ocupa al menos un byte: con más caracteres que el tope ya no entra, y no se recorre.
		if (content.length() > MAX_FILE_BYTES) {
			throw tooLarge();
		}
		if (!Texts.isWellFormed(content)) {
			throw Texts.invalid("El contenido de un archivo tiene caracteres mal formados.");
		}
		long bytes = Texts.utf8Bytes(content, MAX_FILE_BYTES);
		if (bytes > MAX_FILE_BYTES) {
			throw tooLarge();
		}
		return (int) bytes;
	}

	private static RuntimeException tooLarge() {
		return Texts.invalid("Un archivo tiene como mucho " + MAX_FILE_BYTES + " bytes.");
	}
}
