package com.aulaquest.grader.archive;

/** Un tar como el de GitHub con varios archivos, para los tests de otros paquetes. */
public final class TarFiles {

	private TarFiles() {
	}

	/** @param pathsAndContents de a pares: ruta y contenido */
	public static byte[] of(String... pathsAndContents) {
		Tar tar = Tar.tar();
		for (int i = 0; i < pathsAndContents.length; i += 2) {
			tar.file(pathsAndContents[i], pathsAndContents[i + 1]);
		}
		return tar.end();
	}
}
