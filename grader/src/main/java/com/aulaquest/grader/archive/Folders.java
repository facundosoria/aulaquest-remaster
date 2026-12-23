package com.aulaquest.grader.archive;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** Carpetas sin seguir enlaces: un enlace o una juntura son una entrada más, no la carpeta a la que apuntan. */
public final class Folders {

	private Folders() {
	}

	/** Una carpeta de verdad. En Windows una juntura se presenta como carpeta y "otro" a la vez. */
	public static boolean isReal(Path path) throws IOException {
		BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class,
				LinkOption.NOFOLLOW_LINKS);
		return attributes.isDirectory() && !attributes.isOther();
	}

	/** Borra lo que hay en esa ruta. De un enlace o una juntura borra la entrada y deja en paz su destino. */
	public static void delete(Path path) throws IOException {
		if (isReal(path)) {
			try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
				for (Path child : children) {
					delete(child);
				}
			}
		}
		Files.delete(path);
	}
}
